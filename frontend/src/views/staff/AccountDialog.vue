<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount, ref, shallowRef } from 'vue'
import { BriefcaseBusiness, ChevronRight, KeyRound, LogOut, Power, ShieldCheck } from 'lucide-vue-next'
import { api, RequestError, toast } from '../../api'
import Modal from '../../components/Modal.vue'
import { roleTitles, type Invite, type ManagedAccount, type Me, type Role } from '../../types'
import InviteReceipt from './InviteReceipt.vue'
import { messageOf, numberOf } from './common'

const props = defineProps<{ account?: ManagedAccount; me: Me }>()
const emit = defineEmits<{ close: []; saved: [] }>()
type Action = 'create' | 'position' | 'invite' | 'revoke' | 'status'
type Step = 'menu' | 'edit' | 'confirm' | 'receipt'
const staffRoles = ['care', 'desk', 'admin'] as const
const a = props.account
const isStaff = staffRoles.some(role => role === a?.role)
const canManage = props.me.role === 'admin' && props.me.id !== a?.id
const step = ref<Step>(a ? 'menu' : 'edit')
const action = ref<Action>(a ? 'position' : 'create')
const name = ref('')
const username = ref('')
const role = ref<Role>(a?.role ?? 'care')
const supervisor = ref(a?.supervisor ?? false)
const position = computed(() => ({ role: role.value, supervisor: role.value === 'admin' && supervisor.value }))
const newTitle = computed(() => roleTitles[role.value] + (position.value.supervisor ? ' · 护理主管' : ''))
const unchanged = computed(() => a?.role === role.value && !!a.supervisor === position.value.supervisor)
const saving = ref(false)
const uncertain = ref(false)
const error = ref('')
const invite = shallowRef<Invite>()
const labels = {
  create: '新建员工', position: '调整岗位', revoke: '强制下线',
  invite: a?.activated ? '重置口令' : '重发邀请',
  status: a?.active ? '停用账号' : '启用账号',
}
const confirmLabels = {
  create: '确认创建', position: '确认调整', revoke: '确认下线',
  invite: a?.activated ? '确认重置' : '确认重发',
  status: a?.active ? '确认停用' : '确认启用',
}
const title = computed(() => step.value === 'receipt' ? '交付激活码' : step.value === 'menu' ? '管理账号' : labels[action.value])
const endsSharing = computed(() => a?.role === 'family' && ((action.value === 'invite' && a.activated) || (action.value === 'status' && a.active)))
const dangerous = computed(() => action.value === 'revoke' || (action.value === 'status' && a?.active)
  || (action.value === 'invite' && (a?.activated || endsSharing.value)))

function allowed(op: Action) {
  if (!canManage) return false
  if (!a || op === 'create') return !a && op === 'create'
  if (op === 'position') return isStaff && !a.assigned
  if (op === 'status') return !a.active || !a.assigned
  return a.active && (op === 'invite' || a.activated)
}
function choose(op: Action) {
  if (!allowed(op)) return
  action.value = op
  step.value = op === 'position' ? 'edit' : 'confirm'
}
function verifyStaff() {
  if (!staffRoles.some(r => r === role.value)) return '请选择员工岗位'
  if (a) return unchanged.value ? '岗位和主管授权均未变化' : ''
  if (!name.value.trim() || name.value.trim().length > 40) return '请输入 1 至 40 个字符的姓名'
  if (!/^[A-Za-z][A-Za-z0-9._-]{3,31}$/.test(username.value.trim())) return '请按账号命名规则填写登录账号'
  if (username.value.trim().toLowerCase() === 'tester') return '该账号名已保留，请换一个登录账号'
  return ''
}
function preview() {
  error.value = verifyStaff()
  if (!error.value) step.value = 'confirm'
}
function close() {
  if (saving.value) return
  invite.value = undefined
  if (uncertain.value) emit('saved')
  emit('close')
}
// 避免浏览器通过前进、后退缓存恢复已经交付的激活码。
function dismissReceipt() {
  if (invite.value) close()
}
onMounted(() => window.addEventListener('pagehide', dismissReceipt))
onBeforeUnmount(() => window.removeEventListener('pagehide', dismissReceipt))

function back() {
  error.value = ''
  if (step.value === 'confirm' && (action.value === 'position' || action.value === 'create')) step.value = 'edit'
  else if (a) step.value = 'menu'
  else close()
}

async function submit() {
  const op = action.value
  if (step.value !== 'confirm' || saving.value || uncertain.value || !allowed(op)) return
  if (op === 'create' || op === 'position') {
    error.value = verifyStaff()
    if (error.value) return
  }
  error.value = ''
  saving.value = true
  try {
    if (!a) {
      invite.value = await api<Invite>('/accounts/staff', { username: username.value.trim(), name: name.value.trim(), ...position.value })
    } else {
      const path = '/accounts/' + a.id
      if (op === 'invite') invite.value = await api<Invite>(path + '/invite', {})
      if (op === 'position') await api(path + '/position', position.value)
      if (op === 'revoke') await api(path + '/sessions/revoke', {})
      if (op === 'status') await api(path + '/status', { active: !a.active })
    }
    emit('saved')
    if (invite.value) {
      step.value = 'receipt'
    } else {
      toast(labels[op] + '成功')
      emit('close')
    }
  } catch (e) {
    error.value = messageOf(e)
    // 断线后无法判断写入是否完成，先刷新名单，避免重复创建或覆盖新码。
    uncertain.value = e instanceof RequestError && e.status === 0
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <Modal :key="step" :title="title" @close="close">
    <p v-if="!canManage" class="error" role="alert">无法管理此账号</p>
    <InviteReceipt v-else-if="step === 'receipt' && invite" :invite="invite" @close="close"/>
    <div v-else class="stack">
      <div v-if="a" class="identity">
        <h3>{{ a.name }} <span>· {{ a.username }}</span></h3>
        <p>{{ roleTitles[a.role] }}{{ a.supervisor ? ' · 护理主管' : '' }} · {{ !a.active ? '已停用' : a.activated ? '已激活' : '待激活' }}
          <span v-if="a.personId != null"> · {{ numberOf(a.personId) }}</span>
        </p>
      </div>
      <template v-if="step === 'menu' && a">
        <p v-if="a.assigned" class="caution">仍负责 {{ a.assigned }} 位在住长者。请先在长者档案中转派护理员，再调整岗位或停用账号。</p>
        <p v-if="!a.active" class="muted">启用账号后，方可重新发放激活码。</p>
        <div class="options">
          <button v-if="a.active" @click="choose('invite')"><KeyRound :size="19"/>{{ labels.invite }}<ChevronRight :size="18"/></button>
          <button v-if="isStaff" :disabled="!allowed('position')" @click="choose('position')"><BriefcaseBusiness :size="19"/>调整岗位<ChevronRight :size="18"/></button>
          <button v-if="allowed('revoke')" @click="choose('revoke')"><LogOut :size="19"/>强制下线<ChevronRight :size="18"/></button>
          <button :class="{ stop: a.active }" :disabled="!allowed('status')" @click="choose('status')"><Power :size="19"/>{{ labels.status }}<ChevronRight :size="18"/></button>
        </div>
      </template>

      <form class="stack" v-else-if="step === 'edit'" @submit.prevent="preview">
        <template v-if="!a">
          <label class="field">员工姓名<input v-model="name" required maxlength="40" autocomplete="off" placeholder="请输入姓名"></label>
          <label class="field">登录账号
            <input v-model="username" required maxlength="32" autocomplete="off" autocapitalize="off" spellcheck="false" placeholder="以英文字母开头" aria-describedby="username-rule">
          </label>
          <small class="muted" id="username-rule">4 至 32 位，首位为英文字母，其余可用英文字母、数字、点、下划线或短横线。</small>
        </template>
        <label class="field">员工岗位
          <select v-model="role" @change="supervisor = false">
            <option v-for="r in staffRoles" :key="r" :value="r">{{ roleTitles[r] }}</option>
          </select>
        </label>
        <div class="field" v-if="role === 'admin'">
          <label class="row"><input type="checkbox" v-model="supervisor">授予护理主管权限</label>
          <small class="muted">长者已退住，或原护理员已调岗、停用时，由本院护理主管核实记录异议。</small>
        </div>
        <p v-if="error" class="error" role="alert">{{ error }}</p>
        <div class="actions">
          <button type="button" class="btn outline" @click="back">{{ a ? '返回' : '取消' }}</button>
          <button type="submit" class="btn" :disabled="!!a && unchanged">下一步</button>
        </div>
      </form>

      <template v-else-if="step === 'confirm'">
        <template v-if="action === 'create'">
          <div class="identity">
            <h3>{{ name.trim() }} <span>· {{ username.trim() }}</span></h3>
            <p>{{ me.siteName }} · {{ newTitle }}</p>
          </div>
          <p>请核对姓名、账号和岗位。创建后将生成一次性激活码，由本人激活账号。</p>
        </template>
        <template v-else-if="action === 'position'">
          <strong class="row"><ShieldCheck :size="19"/>调整为 {{ newTitle }}</strong>
          <p>请核实岗位和主管授权。重新登录后，此员工将按新权限访问本院数据。</p>
        </template>
        <p v-else-if="action === 'invite'">{{ a?.activated ? '请先核实本人身份。重置后原口令、所有登录会话和旧激活码立即失效，本人需使用新码重新激活。' : '原激活码将立即失效，请将新码交给账号本人。' }}</p>
        <p v-else-if="action === 'revoke'">该账号在所有设备上的登录会话将立即失效。本人可重新登录。</p>
        <p v-else-if="a?.active">停用后此账号将无法继续登录。已有的业务记录会保留。</p>
        <p v-else>启用后，本人可按账号激活状态和当前权限继续使用。</p>
        <p v-if="endsSharing" class="caution">该家属的现有共享将结束。后续查看长者资料需重新授权。</p>
        <p v-else-if="(action === 'create' || action === 'position') && role === 'admin'" class="caution">院方管理员可查看本院档案并管理其他账号，请确认已获授权。</p>
        <p v-if="error" class="error" role="alert">{{ error }}</p>
        <button v-if="uncertain" class="btn" @click="close">返回名单并刷新</button>
        <div v-else class="actions">
          <button class="btn outline" :disabled="saving" @click="back">返回</button>
          <button class="btn" :class="{ danger: dangerous }" :disabled="saving" @click="submit">
            {{ saving ? '正在提交…' : confirmLabels[action] }}
          </button>
        </div>
      </template>
    </div>
  </Modal>
</template>

<style scoped>
.identity{padding:16px;border-radius:14px;background:var(--soft);color:var(--strong)}
.identity span,.identity p,small{font-size:14px;font-weight:400}
.identity p{margin-top:4px}
#username-rule{margin-top:-10px}
.options button{display:flex;align-items:center;gap:12px;width:100%;padding:16px 10px;color:var(--g)}
.options button+button{border-top:1px solid var(--line)}
.options button:not(:disabled):hover{background:var(--bg)}
.options button svg:last-child{margin-left:auto}
.options .stop{color:#a64334}
.caution{padding:13px 15px;border-radius:12px;background:#fff4df;color:#80501a;font-size:15px}
.actions{display:grid;grid-template-columns:minmax(0,1fr) minmax(0,1.45fr);gap:10px;margin-top:4px}
</style>
