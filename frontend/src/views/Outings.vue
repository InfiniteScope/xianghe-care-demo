<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { ArrowRight, CalendarDays, CircleAlert, Footprints, Plus, RefreshCw, Search, Type } from 'lucide-vue-next'
import { api, RequestError, toast } from '../api'
import type { Me, Outing, OutingBoard } from '../types'
import Modal from '../components/Modal.vue'
import { displayTime, stayCode } from './desk/people'

const props = defineProps<{ me: Me }>()
const elder = computed(() => props.me.role === 'elder')
const mayApply = computed(() => ['elder', 'desk', 'care'].includes(props.me.role))
const statuses = { PENDING:'待审批', APPROVED:'待离院', AWAY:'外出中', RETURNED:'已返院', REJECTED:'已驳回', CANCELLED:'已取消' }
const actions = { APPROVE:'同意申请', REJECT:'驳回申请', LEAVE:'登记离院', RETURN:'登记返院', CANCEL:'取消申请' }
type Action = keyof typeof actions
const notices: Record<Action, string> = {
  APPROVE:'同意后，请长者实际离院时到前台登记。',
  REJECT:'请说明原因，方便长者调整安排。',
  LEAVE:'请确认长者已实际离院。系统将记录当前时间，床位继续保留。',
  RETURN:'请确认长者已回到院内。系统将记录实际返院时间。',
  CANCEL:'取消后如需外出，请重新申请。'
}
const board = ref<OutingBoard>()
const extra = ref(false)
const error = ref('')
const saving = ref(false)
const loading = ref(false)
const query = ref('')
const filters = ['进行中', '已结束', '全部记录'] as const
const filter = ref<typeof filters[number]>('进行中')
const dialog = ref<'NEW' | Action>()
const target = ref<Outing>()
const form = reactive({ stayId:0, reason:'', companion:'', plannedAt:'', expectedAt:'' })
const note = ref('')
const warning = ref('')
const active = (o: Outing) => ['PENDING','APPROVED','AWAY'].includes(o.state)
const ongoing = computed(() => (board.value?.outings ?? []).filter(active))
const available = computed(() => {
  const occupied = new Set(ongoing.value.map(o => o.stayId))
  return (board.value?.residents ?? []).filter(r => !occupied.has(r.stayId))
})
const now = computed(() => board.value?.now.slice(0,16) ?? '')
// 接口统一按北京时间返回 ISO 时间，和服务端一样，超过预计返院时刻才算逾期。
const expired = (o: Outing) => o.expectedAt < (board.value?.now ?? '')
const overdue = (o: Outing) => o.state === 'AWAY' && expired(o)
const lateCount = computed(() => ongoing.value.filter(overdue).length)
const shown = computed(() => {
  const needle = query.value.trim().normalize('NFKC').toLowerCase()
  return (board.value?.outings ?? []).filter(o => {
    if (filter.value !== '全部记录' && active(o) !== (filter.value === '进行中')) return false
    return !needle || [o.name, o.bed, stayCode(o.stayId)].some(s => s.toLowerCase().includes(needle))
  }).sort((a,b) => Number(overdue(b)) - Number(overdue(a)) || b.id-a.id)
})
function permitted(o: Outing): Action[] {
  if (props.me.role === 'admin' && o.state === 'PENDING') return expired(o) ? ['REJECT'] : ['APPROVE','REJECT']
  if (props.me.role === 'desk' && o.state === 'AWAY') return ['RETURN']
  if (props.me.role === 'desk' && o.state === 'APPROVED' && !expired(o)) return ['LEAVE','CANCEL']
  if (mayApply.value && (o.state === 'PENDING' || o.state === 'APPROVED')) return ['CANCEL']
  return []
}
function toggleSize() {
  extra.value = !extra.value
  try { localStorage.setItem('xianghe.extraText', String(extra.value)) } catch { /* 仅本页生效 */ }
}

function resetDialog() {
  dialog.value = undefined
  target.value = undefined
  note.value = warning.value = ''
  Object.assign(form, {stayId:0, reason:'', companion:'', plannedAt:'', expectedAt:''})
}
function begin() {
  const options = available.value
  if (!board.value || !options.length || saving.value) return
  resetDialog()
  form.stayId = options.length === 1 ? options[0].stayId : 0
  // 将服务器的北京时间当作日历刻度运算，避免设备时区改变填单结果。
  const minute = Date.parse(now.value + ':00Z')
  form.plannedAt = new Date(minute + 15 * 60000).toISOString().slice(0,16)
  form.expectedAt = new Date(minute + 135 * 60000).toISOString().slice(0,16)
  dialog.value = 'NEW'
}
function confirm(o: Outing, action: Action) {
  if (!permitted(o).includes(action)) return
  resetDialog()
  target.value = o
  dialog.value = action
}

let generation = 0
let interval = 0
async function refresh() {
  if (props.me.role === 'family' || saving.value || document.hidden) return
  const request = ++generation
  loading.value = true
  try {
    const fresh = await api<OutingBoard>('/outings')
    if (request !== generation) return
    board.value = fresh
    error.value = ''
    // 后台审批、转派、退住后，不允许继续用旧的长者、旧状态执行操作。
    const old = target.value
    if ((old && !fresh.outings.some(o => o.id === old.id && o.state === old.state)) ||
        (dialog.value === 'NEW' && form.stayId && !available.value.some(r => r.stayId === form.stayId))) {
      resetDialog()
      toast('外出信息或在住名单有变，请重新核对')
    }
  } catch (e) {
    if (request !== generation) return
    resetDialog()
    board.value = undefined
    error.value = (e as Error).message
  } finally {
    if (request === generation) loading.value = false
  }
}

async function submit() {
  const action = dialog.value
  if (!action || saving.value) return
  const creating = action === 'NEW'
  if (creating) {
    if (!available.value.some(r => r.stayId === form.stayId)) { warning.value='请选择在住长者'; return }
    if (!form.reason.trim() || !form.companion.trim()) { warning.value='请填写外出事由和陪同人'; return }
    if (!form.plannedAt || form.plannedAt < now.value) { warning.value='计划离院不能早于当前时间'; return }
    if (!form.expectedAt || form.expectedAt <= form.plannedAt) { warning.value='预计返院应晚于计划离院'; return }
  } else if (action === 'REJECT' && !note.value.trim()) { warning.value='请填写驳回原因'; return }

  const current = ++generation
  loading.value = false
  saving.value = true
  warning.value = ''
  try {
    if (creating) {
      await api('/outings', {...form, reason:form.reason.trim(), companion:form.companion.trim()})
    } else {
      await api('/outings/' + target.value!.id + '/action', {action, note:note.value.trim() || undefined})
    }
    if (current !== generation) return
    filter.value = ['REJECT', 'CANCEL', 'RETURN'].includes(action) ? '已结束' : '进行中'
    if (creating) query.value = ''
    resetDialog()
    toast(creating ? '已提交外出申请，请等待院方审批' : actions[action] + '成功')
  } catch (e) {
    if (current !== generation) return
    if (e instanceof RequestError && e.status === 400) {
      warning.value = e.message
      return
    }
    resetDialog()
    toast((e as Error).message)
  } finally {
    if (current === generation) {
      saving.value = false
      void refresh()
    }
  }
}
function visibility() {
  if (document.hidden) {
    ++generation
    resetDialog()
    board.value = undefined
    query.value = ''
    saving.value = loading.value = false
  } else void refresh()
}
onMounted(() => {
  if (elder.value) {
    try { extra.value = localStorage.getItem('xianghe.extraText') === 'true' } catch { /* 默认大字 */ }
  }
  void refresh()
  interval = window.setInterval(refresh, 30000)
  document.addEventListener('visibilitychange', visibility)
})
onUnmounted(() => {
  ++generation
  window.clearInterval(interval)
  document.removeEventListener('visibilitychange', visibility)
})
</script>

<template>
  <section class="outings stack" :class="{elder, extra}">
    <div class="split top">
      <h1>外出登记</h1>
      <div class="row tools">
        <button v-if="elder" class="link" aria-label="切换特大字" :aria-pressed="extra" @click="toggleSize">
          <Type :size="20"/>{{ extra ? '切回大字' : '特大字' }}
        </button>
        <button class="link" :disabled="loading || saving" @click="refresh">
          <RefreshCw :size="18" :class="{spin:loading}"/>刷新
        </button>
      </div>
    </div>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-else-if="!board" class="card empty" role="status">{{ me.role === 'family' ? '当前身份无权查看外出记录' : '正在读取外出记录…' }}</p>
    <template v-else>
      <div class="card leaving">
        <div class="copy stack">
          <h2>{{ elder ? '出门和回来，都请到前台登记' : me.role === 'admin' ? '外出审批与返院跟进' : '先申请，审批通过后再到前台登记' }}</h2>
          <p>外出期间保留床位。已订的餐食请提前与工作人员协调。</p>
          <button v-if="mayApply && available.length" class="btn" @click="begin">
            <Plus :size="21" aria-hidden="true"/>申请外出
          </button>
          <p v-else-if="mayApply && board.residents.length" class="hint">
            {{ elder ? '您已有一条进行中的申请。' : '当前名单中的长者均有进行中的申请。' }}
          </p>
        </div>
      </div>
      <p v-if="lateCount" class="row error" role="status">
        <CircleAlert :size="22"/>{{ elder ? '已到预计返院时间，请联系前台确认返院情况。' : lateCount + ' 位长者逾期未归，请及时核实返院情况。' }}
      </p>
      <p v-if="!board.residents.length && !board.outings.length" class="card empty">
        {{ elder ? '暂未查到您的在住信息，请联系前台核对。' : me.role === 'care' ? '暂无您负责的在住长者。' : '本院暂无在住长者。' }}
      </p>
      <template v-else>
        <div class="split controls">
          <div role="group" aria-label="外出记录筛选" class="filters">
            <button v-for="value in filters" :key="value" :aria-pressed="filter===value" @click="filter=value">{{ value }}</button>
          </div>
          <label v-if="!elder" class="search">
            <Search :size="19" aria-hidden="true"/>
            <input type="search" v-model="query" placeholder="姓名、床号或入住单号" aria-label="查找外出记录">
          </label>
        </div>
        <div v-if="!shown.length" class="empty card">
          <Footprints :size="31" aria-hidden="true"/>
          <p>{{ query.trim() ? '没有匹配的外出记录' : filter==='进行中' ? '暂无进行中的外出申请' : '暂无相关外出记录' }}</p>
          <button v-if="query" class="link" @click="query=''">清除搜索</button>
        </div>
        <div v-else class="entries">
          <article v-for="o in shown" :key="o.id" :data-outing-id="o.id" class="card stack entry" :class="{late:overdue(o)}">
            <div class="split headline">
              <h3>{{ o.name }} <small v-if="!elder">{{ o.bed }} · {{ stayCode(o.stayId) }}</small></h3>
              <span class="tag" :class="o.state">{{ overdue(o) ? '逾期未归' : statuses[o.state] }}</span>
            </div>
            <p class="purpose">{{ o.reason }} <span class="muted"> · 陪同人 {{ o.companion }}</span></p>
            <div class="journey">
              <div><span>计划离院</span><strong>{{ displayTime(o.plannedAt) }}</strong></div>
              <ArrowRight :size="18" aria-hidden="true"/>
              <div><span>预计返院</span><strong>{{ displayTime(o.expectedAt) }}</strong></div>
            </div>
            <p v-if="o.leftAt" class="row actual">
              <CalendarDays :size="18" aria-hidden="true"/>
              <span>实际离院 {{ displayTime(o.leftAt) }}</span>
              <span v-if="o.returnedAt">实际返院 {{ displayTime(o.returnedAt) }}</span>
            </p>
            <p v-if="o.note" class="muted">{{ o.state==='REJECTED' ? '驳回原因' : '备注' }}　{{ o.note }}</p>
            <p v-if="expired(o) && (o.state==='PENDING' || o.state==='APPROVED')" class="warn">
              预计返院时间已过，请取消或驳回后重新申请。
            </p>
            <div v-if="permitted(o).length" class="row actions">
              <button v-for="action in permitted(o)" :key="action" class="btn"
                :class="{outline:action==='CANCEL' || action==='REJECT'}" @click="confirm(o,action)">{{ actions[action] }}</button>
            </div>
          </article>
        </div>
      </template>
    </template>

    <Modal v-if="dialog" :title="dialog==='NEW' ? '申请外出' : actions[dialog]" @close="!saving && resetDialog()">
      <form class="stack" @submit.prevent="submit" :aria-busy="saving">
        <template v-if="dialog==='NEW'">
          <label class="field">长者
            <select v-model.number="form.stayId" aria-label="长者" required>
              <option disabled :value="0">请选择长者</option>
              <option v-for="r in available" :key="r.stayId" :value="r.stayId">{{ r.name }} · {{ r.bed }} · {{ stayCode(r.stayId) }}</option>
            </select>
          </label>
          <label class="field">外出事由
            <input v-model="form.reason" maxlength="120" required placeholder="例如，家人陪同散步">
          </label>
          <label class="field">陪同人
            <input v-model="form.companion" maxlength="40" required placeholder="无人陪同请填“独自”">
          </label>
          <label class="field">计划离院
            <input type="datetime-local" v-model="form.plannedAt" :min="now" required>
          </label>
          <label class="field">预计返院
            <input type="datetime-local" v-model="form.expectedAt" :min="form.plannedAt || now" required>
          </label>
          <p class="muted">请填写北京时间。审批通过后，离院和返院都需要在前台登记。</p>
        </template>
        <template v-else-if="target">
          <h3>{{ target.name }} · {{ target.bed }}</h3>
          <p>{{ target.reason }} · 陪同人 {{ target.companion }}</p>
          <p>计划离院　{{ displayTime(target.plannedAt) }}<br>预计返院　{{ displayTime(target.expectedAt) }}</p>
          <p class="muted">{{ notices[dialog] }}</p>
          <label v-if="dialog==='REJECT'" class="field">驳回原因
            <textarea v-model="note" rows="3" maxlength="200" required placeholder="向申请人说明需要调整的事项"></textarea>
          </label>
        </template>
        <p v-if="warning" class="error" role="alert">{{ warning }}</p>
        <div class="row actions">
          <button type="button" class="btn outline" :disabled="saving" @click="resetDialog">返回</button>
          <button type="submit" class="btn" :disabled="saving" :class="{danger:dialog==='REJECT'}">
            {{ saving ? '正在办理…' : dialog==='NEW' ? '提交申请' : '确认办理' }}
          </button>
        </div>
      </form>
    </Modal>
  </section>
</template>

<style scoped>
.outings{max-width:1140px;margin:0 auto;overflow-wrap:anywhere;gap:var(--gap)}
.outings.elder{max-width:900px;font-size:20px}
.outings.extra{font-size:24px}
.elder :deep(dialog){font-size:inherit}
.elder :deep(dialog h2),.elder h2{font-size:1.15em}
.elder h1{font-size:1.4em}
.elder h3{font-size:1.05em}
.elder button{min-height:54px}
.elder .tag{font-size:1em}
.top,.headline,.tools,.actions,.controls,.actual{flex-wrap:wrap}
.tools{gap:20px}
.link{min-height:44px}
.leaving{border-color:#dbe6d6;padding:clamp(18px,3vw,32px);background:linear-gradient(95deg,#f8f9ec 6%,#f8f9ecf7 43%,#f8f9ec00 93%),url('../assets/courtyard.webp') right 58%/58% auto no-repeat,#f8f9ec}
.copy{width:63%;justify-items:start;gap:10px}
.copy h2{color:var(--strong);font-family:var(--serif);font-size:1.4em}
.copy p{color:#3c5d4e;line-height:1.65}
.copy .btn{margin-top:6px}
.copy .hint{font-weight:600}
.filters{display:flex;align-items:stretch;gap:4px;background:#e4ece6;border-radius:15px;padding:4px;max-width:100%;min-width:0}
.filters button{padding:8px 15px;border-radius:12px;min-height:42px;line-height:1.32;color:#3b5e52}
.filters button[aria-pressed=true]{color:var(--strong);background:white;font-weight:650;box-shadow:0 2px 6px #2d634315}
.search{position:relative;display:flex;align-items:center;max-width:100%;width:300px}
.search svg{position:absolute;left:13px;color:var(--sub);pointer-events:none}
.search input[type=search]:not([type=radio]){padding-left:40px}
.empty svg{margin:0 auto 10px;color:#648e77}
.entries{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,440px),1fr));gap:16px;align-items:start}
.entry{gap:13px;animation:appear .22s var(--ease)}
.entry.late{border-color:#e2aa8e}
.headline small{color:var(--sub);font-size:.85em;font-weight:500}
.tag.PENDING{background:#fff2d8;color:#795417}
.tag.APPROVED{background:#e9f2fd;color:#275f83}
.tag.RETURNED,.tag.CANCELLED{background:#eff2ef;color:#4b6259}
.late .tag,.tag.REJECTED,.warn{background:#fff1e9;color:#933820}
.warn{padding:10px 14px;border-radius:12px}
.journey{display:grid;grid-template-columns:minmax(0,1fr) auto minmax(0,1fr);align-items:center;gap:12px;background:#f4f8f5;border-radius:15px;padding:12px 16px;color:var(--g)}
.journey span{display:block;color:var(--sub);font-size:.94em;margin-bottom:3px}
.journey strong{color:var(--ink)}
.journey>div:last-child{text-align:right}
.actual{color:var(--sub);gap:5px 13px}
.actions{justify-content:flex-end}
form input,form select,form textarea{display:block;max-width:100%}
input[type=datetime-local]{min-inline-size:0}
@media(max-width:720px){
  .search,.filters{width:100%}
  .filters button{flex:1;padding-inline:3px}
  .leaving{background-size:auto,cover;background-position:center;background-image:linear-gradient(95deg,#f8f9ec 2%,#f8f9ecf5 57%,#f8f9ecc7),url('../assets/courtyard.webp')}
  .copy{width:100%}
  .copy h2{font-size:1.2em}
  .tools{gap:11px}
}
@media(max-width:480px){
  .elder .filters{flex-wrap:wrap}
  .elder .filters button{flex:1 1 80px}
  .extra .filters button{flex-basis:100%}
  .journey{grid-template-columns:minmax(0,1fr);gap:6px}
  .journey strong{font-size:.95em}
  .journey>div,.journey>div:last-child{display:flex;flex-wrap:wrap;justify-content:space-between;gap:3px 7px;text-align:left}
  .journey>svg{display:none}
  .actions button{flex:1 1 auto}
  .copy .btn{width:100%}
}
@media(max-height:535px) and (orientation:landscape){
  .leaving{padding:14px 20px}
  .copy{width:82%;gap:5px}
  .leaving{background-image:linear-gradient(95deg,#f8f9ec 20%,#f8f9eced 76%,#f8f9ec99),url('../assets/courtyard.webp')}
}
@keyframes spin{to{transform:rotate(360deg)}}
.spin{animation:spin 1s linear infinite}
</style>
