<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, shallowRef } from 'vue'
import { Plus, RefreshCw, ShieldCheck } from 'lucide-vue-next'
import { api, toast } from '../api'
import type { Me, Bed, Care, Stay, Staff, Audit, CareOverview } from '../types'
import { chinaTime, messageOf } from './staff/common'
import Overview from './staff/Overview.vue'
import People from './staff/People.vue'
import Records from './staff/Records.vue'
import RecordDialog from './staff/RecordDialog.vue'
import Rooms from './staff/Rooms.vue'
import Team from './staff/Team.vue'
import AuditLog from './staff/AuditLog.vue'

const props = defineProps<{ me: Me; page: string; intent?: string }>()
const emit = defineEmits<{ navigate: [page: string, intent?: string] }>()
function navigate(page: string, intent?: string) {
  emit('navigate', page, intent)
}
const nurse = props.me.role === 'care'
const supervisor = computed(() => props.me.role === 'admin' && props.me.supervisor)
const overview = !nurse && props.page === 'home'
const directory = props.page === 'people' || (nurse && props.page === 'home')
const journal = props.page === 'records' || props.page === 'requests'
const titles: Record<string, string> = {
  home: nurse ? '我的长者' : '院务概览',
  people: '长者档案', rooms: '房间床位', records: '护理记录',
  staff: '员工管理', events: '操作日志', requests: '更正申请',
}
const loading = ref(false)
const ready = ref(false)
const error = ref('')
const updated = ref('')
const totals = shallowRef<CareOverview>()
const today = computed(() => totals.value?.today ?? updated.value.slice(0, 10))
const beds = shallowRef<Bed[]>([])
const stays = shallowRef<Stay[]>([])
const staff = shallowRef<Staff[]>([])
const records = shallowRef<Care[]>([])
// 接班人可查阅上一位护理员的记录，但这些异议由主管接办，不计入接班人的待核对数。
const myRequests = computed(() => records.value.filter(r => r.pending && r.authorId === props.me.id))
const events = shallowRef<Audit[]>([])
const dialog = shallowRef<{ record?: Care; person?: Stay } | null>(null)
const rooms = ref<InstanceType<typeof Rooms>>()
const weekday = computed(() => '日一二三四五六'[new Date(today.value + 'T00:00:00Z').getUTCDay()])

// 保存与手动刷新可能重叠，旧请求不能覆盖写入后重新读取的结果。
let requestId = 0
async function refresh() {
  const id = ++requestId
  loading.value = true
  error.value = ''
  try {
    const [units, patients, team, notes, logs, summary] = await Promise.all([
      overview || props.page === 'rooms' ? api<Bed[]>('/beds') : [],
      directory || props.page === 'staff' || journal ? api<Stay[]>('/stays') : [],
      !nurse && (directory || props.page === 'staff') ? api<Staff[]>('/staff') : [],
      directory || journal ? api<Care[]>('/records') : [],
      overview || props.page === 'events' ? api<Audit[]>('/audit') : [],
      overview ? api<CareOverview>('/records/overview') : undefined,
    ])
    if (requestId !== id) return
    beds.value = units
    stays.value = patients
    staff.value = team
    // 服务端已按护理实际发生时间、日志流水号分别倒序。
    records.value = notes
    events.value = logs
    totals.value = summary
    updated.value = chinaTime()
    ready.value = true
  } catch (e) {
    if (requestId !== id) return
    dialog.value = null
    error.value = messageOf(e)
    ready.value = false
  } finally {
    if (requestId === id) loading.value = false
  }
}

function afterSave() {
  dialog.value = null
  refresh()
}

// 登记异议后从服务端重新取回本条及复核权限，避免用本地状态推断主管能否更正。
async function afterReport(id: number) {
  const previous = dialog.value
  await refresh()
  if (dialog.value !== previous || !ready.value) return
  const record = records.value.find(r => r.id === id)
  dialog.value = record ? { record } : null
  if (!record) toast('异议已登记，该条记录的可见范围已变化，请重新查找')
}
function resumeDirectory() {
  // 返回名单时核对最新分工。录入弹窗使用自己的保存流程，不能被刷新打断。
  if (document.hidden || loading.value || dialog.value) return
  void refresh()
}
onMounted(()=>{
  void refresh()
  if (nurse && directory) {
    document.addEventListener('visibilitychange', resumeDirectory)
    window.addEventListener('focus', resumeDirectory)
  }
})
onUnmounted(()=>{
  ++requestId
  document.removeEventListener('visibilitychange', resumeDirectory)
  window.removeEventListener('focus', resumeDirectory)
})
</script>

<template>
  <div class="work-area">
    <header class="split">
      <div>
        <div class="title-line">
          <h1>{{ titles[page] }}</h1>
          <span v-if="supervisor && (overview || journal)" class="supervisor"><ShieldCheck :size="15"/>护理主管</span>
        </div>
        <p class="muted date-line" v-if="ready && (overview || nurse)">
          {{ Number(today.slice(5,7)) }}月{{ Number(today.slice(8)) }}日<span class="day"> 星期{{ weekday }}</span>
          <span v-if="nurse"> · 负责 {{ stays.length }} 位长者</span>
          <span v-else> · {{ me.siteName }}</span>
        </p>
      </div>
      <div class="row">
        <span v-if="ready && (overview || directory)" class="fresh">{{ loading ? '正在刷新' : updated.slice(11, 16) + ' 更新' }}</span>
        <button class="reload" aria-label="刷新数据" title="刷新数据" :disabled="loading" @click="refresh">
          <RefreshCw :size="18" :class="{ loading }"/>
        </button>
        <button v-if="nurse && page !== 'requests' && ready" class="btn" :disabled="!stays.length || loading" @click="dialog = {}">
          <Plus :size="18"/>记护理
        </button>
        <button v-if="page === 'rooms' && ready" class="btn" :disabled="loading" @click="rooms?.create()">
          <Plus :size="18"/>新增房间
        </button>
      </div>
    </header>
    <section v-if="error" class="card empty" role="alert">
      <p>{{ error }}</p><button class="link" @click="refresh">重新加载</button>
    </section>
    <p v-else-if="!ready" class="empty" role="status">正在读取院内数据…</p>
    <template v-else>
      <Overview v-if="overview && totals" :beds :totals :today :supervisor @navigate="navigate"/>
      <People v-if="directory" :nurse :stays :staff :records :today :intent :pending-count="myRequests.length" @add="dialog = { person: $event }" @navigate="navigate"
        @read="dialog = { record: $event }" @refresh="refresh"/>
      <Records v-if="journal" :records="page === 'requests' ? myRequests : records" :today :stays :supervisor :intent :admin="me.role === 'admin'" :pending-only="page === 'requests'" @read="dialog = { record: $event }"/>
      <Rooms ref="rooms" v-if="page === 'rooms'" :beds :intent @refresh="refresh"/>
      <Team v-if="page === 'staff'" :staff :stays @refresh="refresh"/>
      <AuditLog v-if="overview || page === 'events'" :events :preview="overview" @more="emit('navigate', 'events')"/>
      <RecordDialog v-if="dialog" :key="dialog.record?.pending ? 'pending' : 'normal'" :me :stays
        :record="dialog.record" :person="dialog.person" @close="dialog = null" @saved="afterSave" @refresh="afterSave" @reported="afterReport"/>
    </template>
  </div>
</template>

<style scoped>
.work-area{display:grid;grid-template-columns:minmax(0,1fr);gap:var(--gap);overflow-wrap:anywhere}
.title-line,.supervisor{display:flex;align-items:center;gap:12px;flex-wrap:wrap}
.supervisor{color:var(--g);font-size:13px;gap:5px;font-weight:600;background:var(--soft);padding:3px 9px;border-radius:var(--radius-sm)}
.fresh{margin-right:6px;font-size:13px;color:var(--sub)}
header .row{flex-shrink:0;gap:6px}
.reload{display:grid;place-items:center;height:42px;width:42px;border-radius:50%;color:var(--sub);background:var(--paper);border:1px solid var(--line)}
.reload:hover{background:var(--soft);color:var(--g)}
.date-line{margin-top:4px;font-size:14px}
.work-area :deep(.staff-tools){display:flex;align-items:center;gap:12px;justify-content:space-between;flex-wrap:wrap;margin-bottom:16px}
.work-area :deep(.staff-search){position:relative;display:flex;align-items:center;flex:1 1 250px;max-width:340px;min-width:0}
.work-area :deep(.staff-search svg){position:absolute;left:12px;color:var(--sub)}
.work-area :deep(.staff-search input){padding-left:38px}
.work-area :deep(.chip){display:inline-flex;font-size:13px;padding:3px 9px;border-radius:20px;background:var(--soft);color:var(--strong);white-space:nowrap;align-items:center;gap:4px}
.work-area :deep(.amber){color:#855116;background:#fff2da}
.work-area :deep(:where(.dot)){display:grid;place-items:center;width:42px;height:42px;border-radius:14px;font-size:18px;flex-shrink:0;background:var(--soft);color:var(--g)}
.work-area :deep(.more){width:100%;margin-top:16px}
.work-area :deep(.entry){padding:16px 0;border-top:1px solid var(--line);width:100%;text-align:left}
.work-area :deep(.entry:last-child){padding-bottom:0}
.work-area :deep(.secondary){font-size:14px;color:var(--sub)}
.work-area :deep(button.entry:hover),.work-area :deep(.identity:hover){color:var(--g)}
@media(max-width:650px){
  .work-area :deep(.card){padding:14px}
  .work-area :deep(.staff-search){max-width:none}
  .work-area :deep(.secondary),.date-line{font-size:13px}
  header h1{font-size:23px}
  header .btn{padding-inline:12px;white-space:nowrap}
  header .row{gap:6px}
  .day,.fresh{display:none}
}
@media(max-width:365px){header .row .btn svg{display:none}}
@media(max-height:520px) and (orientation:landscape){.title-line,header>div:first-child{display:flex;align-items:center;gap:16px}.date-line{margin:0}header h1{font-size:22px}}
@media(prefers-reduced-motion:no-preference){.loading{animation:spin 1s linear infinite}@keyframes spin{to{transform:rotate(360deg)}}}
</style>
