<script setup lang="ts">
import { computed, nextTick, onMounted, ref, shallowRef, watch } from 'vue'
import {
  ChevronLeft, ChevronRight, CircleCheck, CirclePause, Clock3, RefreshCw,
  Search, ShieldCheck, UserRoundPlus, UsersRound,
} from 'lucide-vue-next'
import { api } from '../../api'
import { roleTitles, type ManagedAccount, type Me, type Role } from '../../types'
import { messageOf, numberOf, stamp } from './common'
import AccountDialog from './AccountDialog.vue'

const props = defineProps<{ me: Me }>()
const accounts = shallowRef<ManagedAccount[]>([])
const loading = ref(true)
const error = ref('')
const dialog = shallowRef<{ account?: ManagedAccount }>()
const keyword = ref('')
const role = ref<Role | ''>('')
const filters = [
  { key: 'all', label: '全部', icon: UsersRound },
  { key: 'ready', label: '已激活', icon: CircleCheck },
  { key: 'waiting', label: '待激活', icon: Clock3 },
  { key: 'off', label: '已停用', icon: CirclePause },
] as const
const status = ref<typeof filters[number]['key']>('all')
const page = ref(1)
const pageSize = 8
const directory = ref<HTMLElement>()

function stateOf(a: ManagedAccount) {
  return !a.active ? 'off' : a.activated ? 'ready' : 'waiting'
}
const matches = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  return accounts.value.filter(a => {
    if (role.value && a.role !== role.value) return false
    return !q || a.name.toLowerCase().includes(q) || a.username.toLowerCase().includes(q)
      || (a.personId != null && numberOf(a.personId).toLowerCase().includes(q))
  })
})
const counts = computed(() => {
  const result = { all: matches.value.length, ready: 0, waiting: 0, off: 0 }
  for (const a of matches.value) result[stateOf(a)]++
  return result
})
const filtered = computed(() => status.value === 'all' ? matches.value : matches.value.filter(a => stateOf(a) === status.value))
const pages = computed(() => Math.max(1, Math.ceil(filtered.value.length / pageSize)))
const rows = computed(() => filtered.value.slice((page.value - 1) * pageSize, page.value * pageSize))

watch([keyword, role, status], () => { page.value = 1 })
function resetFilters() {
  keyword.value = ''
  role.value = ''
  status.value = 'all'
}

async function changePage(delta: number) {
  page.value = Math.min(pages.value, Math.max(1, page.value + delta))
  await nextTick()
  directory.value?.focus({ preventScroll: true })
  directory.value?.scrollIntoView({ block: 'start' })
}

async function refresh() {
  if (props.me.role !== 'admin') return
  loading.value = true
  error.value = ''
  try {
    accounts.value = await api<ManagedAccount[]>('/accounts')
    page.value = Math.min(page.value, pages.value)
  } catch (e) {
    error.value = messageOf(e)
    accounts.value = []
  } finally {
    loading.value = false
  }
}
onMounted(refresh)
</script>

<template>
  <div v-if="me.role === 'admin'" class="accounts">
    <header class="split">
      <div><h1>账号中心</h1><p class="muted">{{ me.siteName }} · 本院账号</p></div>
      <div class="row">
        <button class="reload" aria-label="刷新账号" title="刷新账号" :disabled="loading" @click="refresh">
          <RefreshCw :size="18" :class="{ loading }"/>
        </button>
        <button class="btn" :disabled="loading || !!error" @click="dialog = {}"><UserRoundPlus :size="18"/>新建员工</button>
      </div>
    </header>

    <section v-if="error" class="card empty" role="alert">
      <p>{{ error }}</p><button class="link" @click="refresh">重新加载</button>
    </section>
    <div v-else-if="loading && !accounts.length" class="card empty" role="status">正在读取账号…</div>
    <section v-else class="card directory" aria-label="账号名单" ref="directory" tabindex="-1" :aria-busy="loading">
      <div class="filters" role="group" aria-label="账号状态">
        <button v-for="item in filters" :key="item.key" :aria-pressed="status === item.key" @click="status = item.key">
          <component :is="item.icon" :size="18"/>{{ item.label }} <b>{{ counts[item.key] }}</b>
        </button>
      </div>
      <div class="tools">
        <label><Search :size="18"/><input type="search" v-model="keyword" aria-label="搜索账号" placeholder="姓名、账号或长者编号"></label>
        <select v-model="role" aria-label="角色筛选">
          <option value="">全部角色</option>
          <option v-for="(label, key) in roleTitles" :key="key" :value="key">{{ label }}</option>
        </select>
        <button class="link" v-if="keyword || role || status !== 'all'" @click="resetFilters">清空筛选</button>
      </div>
      <div v-if="rows.length" class="columns headings" aria-hidden="true">
        <span>姓名与账号</span><span>角色与分工</span><span>状态</span><span>最近登录</span><span>操作</span>
      </div>
      <ul aria-label="本页账号">
        <li class="columns" v-for="a in rows" :key="a.id">
          <div class="identity row">
            <span class="avatar" aria-hidden="true">{{ a.name[0] }}</span>
            <div><strong>{{ a.name }}</strong><p class="secondary">{{ a.username }}</p></div>
          </div>
          <div class="position">
            {{ roleTitles[a.role] }}
            <span class="detail" v-if="a.supervisor"><ShieldCheck :size="14"/>护理主管</span>
            <span class="detail" v-else-if="a.role === 'care'">负责 {{ a.assigned }} 位长者</span>
            <span class="detail" v-else-if="a.personId != null">{{ numberOf(a.personId) }}</span>
          </div>
          <span class="state" :class="stateOf(a)">{{ !a.active ? '已停用' : a.activated ? '已激活' : '待激活' }}</span>
          <span class="secondary login"><span>最近登录 · </span>{{ a.lastLoginAt ? stamp(a.lastLoginAt) : '暂无登录记录' }}</span>
          <span v-if="a.id === me.id" class="self secondary">当前账号</span>
          <button v-else class="manage link" :disabled="loading" :aria-label="'管理 ' + a.name + ' ' + a.username" @click="dialog = { account: a }">管理</button>
        </li>
      </ul>
      <p v-if="!rows.length" class="empty" role="status">{{ accounts.length ? '没有符合筛选条件的账号' : '暂无账号' }}</p>
      <footer v-else class="split">
        <span class="secondary" aria-live="polite">共 {{ filtered.length }} 个账号</span>
        <div class="row">
          <button class="reload" aria-label="上一页" :disabled="page <= 1" @click="changePage(-1)"><ChevronLeft :size="18"/></button>
          <span>{{ page }} / {{ pages }}</span>
          <button class="reload" aria-label="下一页" :disabled="page >= pages" @click="changePage(1)"><ChevronRight :size="18"/></button>
        </div>
      </footer>
    </section>
    <AccountDialog v-if="dialog" :account="dialog.account" :me="me" @close="dialog = undefined" @saved="refresh"/>
  </div>
</template>

<style scoped>
.accounts{display:grid;grid-template-columns:minmax(0,1fr);gap:var(--gap);overflow-wrap:anywhere}
header .muted{margin-top:4px;font-size:14px}
header .row{gap:6px;flex-shrink:0}
.reload{display:grid;place-items:center;height:42px;width:42px;border-radius:50%;color:var(--sub);background:var(--paper);border:1px solid var(--line)}
.reload:not(:disabled):hover,.manage:not(:disabled):hover{background:var(--soft);color:var(--g)}
.directory{container-type:inline-size;scroll-margin-top:84px}
.filters{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));padding:5px;gap:4px;border-radius:16px;background:#f0f4f0}
.filters button{padding:12px 5px;display:flex;align-items:center;justify-content:center;gap:9px;color:var(--sub);border-radius:12px;font-size:15px}
.filters b{font-size:20px;color:var(--ink)}
.filters button:hover{background:#ffffffad}
.filters [aria-pressed=true]{color:var(--g);font-weight:600;background:white;box-shadow:0 2px 9px #0a402314}
.filters [aria-pressed=true] b{color:inherit}
.tools{display:flex;align-items:center;flex-wrap:wrap;gap:12px;margin:18px 0}
.tools label{position:relative;display:flex;align-items:center;flex:1;min-width:0;max-width:400px}
.tools svg{position:absolute;left:12px;color:var(--sub)}
.tools label input{padding-left:38px}
.tools select{width:155px}
.tools .link{min-height:42px;font-size:14px}
ul{margin:0;padding:0;list-style:none}
.columns{display:grid;align-items:center;grid-template-columns:minmax(0,1.4fr) minmax(110px,1fr) minmax(76px,.7fr) minmax(140px,1fr) 64px;gap:14px}
.headings{padding:8px 0;color:var(--sub);font-size:14px}
.headings span:last-child{text-align:center}
li{padding:14px 0;border-top:1px solid var(--line)}
.avatar{display:grid;place-items:center;width:40px;height:40px;flex-shrink:0;border-radius:14px;background:var(--soft);color:var(--g);font-weight:600}
.secondary,.detail{color:var(--sub);font-size:14px}
.detail{display:flex;align-items:center;gap:4px}
.detail:has(svg){color:var(--g)}
.state{justify-self:start;font-size:13px;border-radius:20px;padding:4px 10px;color:var(--strong);background:var(--soft)}
.off{background:#eff0ed;color:#5f665f}
.waiting{background:#fff2da;color:#855116}
.login span{display:none}
.manage{min-height:42px;border-radius:11px;border:1px solid var(--line);font-size:15px}
.self{text-align:center}
footer{border-top:1px solid var(--line);padding-top:14px}
@container (max-width:680px){
  .headings,.filters svg{display:none}
  li.columns{grid-template-columns:minmax(0,1fr) auto;gap:5px 12px}
  .state{grid-area:1/2;justify-self:end}
  .manage,.self{grid-area:2/2/4/3;min-width:62px}
  .login span{display:inline}
  .position,.login{font-size:14px}
  .position{display:flex;align-items:center;gap:3px 10px;flex-wrap:wrap;margin-top:3px}
  .tools .link{margin-left:auto}
}
@container (max-width:470px){
  .filters{padding:4px;gap:2px}
  .filters button{flex-direction:column;gap:1px;font-size:13px;padding:6px 0}
  .filters b{font-size:18px}
  .tools{gap:8px;margin:14px 0}
  .tools label{max-width:none;flex-basis:100%}
  .tools select{width:142px}
  .secondary,.detail{font-size:13px}
  footer .row{gap:6px;font-size:14px}
}
@media(max-width:365px){header .btn svg,.avatar{display:none}header .btn{padding-inline:10px}}
@media(prefers-reduced-motion:no-preference){.loading{animation:spin 1s linear infinite}@keyframes spin{to{transform:rotate(360deg)}}}
</style>
