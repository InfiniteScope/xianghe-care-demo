<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef } from 'vue'
import { BedSingle, CheckCircle2, RefreshCw, UserRoundPlus, Users } from 'lucide-vue-next'
import { api, toast } from '../api'
import type { Bed, Me, Staff, Stay } from '../types'
import Rooms from './desk/Rooms.vue'
import Directory from './desk/Directory.vue'
import Register from './desk/Register.vue'
import Details from './desk/Details.vue'
import { latestVisits } from './desk/people'

const props = defineProps<{ me: Me; page: string }>()
const heading = computed(() => props.page === 'home' ? '房间床位' : props.page === 'people' ? '长者档案' : '入退住记录')
const beds = shallowRef<Bed[]>([])
const visits = shallowRef<Stay[]>([])
const nurses = shallowRef<Staff[]>([])
const people = computed(() => latestVisits(visits.value))
const selected = ref<Stay>()
const startAccess = ref(false)
const admissionId = ref<number>()
const admissionNotice = ref<HTMLElement>()
// Look up the admission by its server ID, never by a bed that may already have a different occupant.
const recent = computed(() => visits.value.find(s => s.id === admissionId.value && !s.dischargedAt))
const form = ref<{ bedId?: number; person?: Stay }>()
const floor = ref(1)
const lastAdmission = ref(0)
const loaded = ref(false)
const loading = ref(false)
const error = ref('')
const counts = computed(() => ({
  free: beds.value.filter(b => b.state === 'FREE').length,
  occupied: beds.value.filter(b => b.state === 'OCCUPIED').length
}))

let activeRequest = 0
async function load() {
  const request = ++activeRequest
  loading.value = true
  try {
    const [rooms, stays, staff] = await Promise.all([
      api<Bed[]>('/beds'), api<Stay[]>('/stays'), api<Staff[]>('/staff')
    ])
    if (request !== activeRequest) return
    beds.value = rooms
    visits.value = stays
    nurses.value = staff.filter(s => s.active && s.role === 'care')
    if (!rooms.some(b => b.floor === floor.value)) floor.value = rooms[0]?.floor ?? 1
    loaded.value = true
    error.value = ''
  } catch (e) {
    if (request === activeRequest) error.value = (e as Error).message || '暂时无法读取数据'
  } finally {
    if (request === activeRequest) loading.value = false
  }
}

function choose(bed: Bed) {
  if (bed.state !== 'OCCUPIED') {
    form.value = { bedId: bed.id }
    return
  }
  const stay = visits.value.find(s => s.id === bed.stayId && s.bedId === bed.id && !s.dischargedAt)
  if (stay) selected.value = stay
  else {
    toast('床位状态有变化，请刷新后重新核对')
    void load()
  }
}

function returnVisit(person: Stay) {
  selected.value = undefined
  form.value = { person }
}

function openAccess(visit: Stay) {
  if (visit.dischargedAt) return
  startAccess.value = true
  selected.value = visit
  admissionId.value = undefined
}

async function close(bedId?: number, createdId?: number) {
  form.value = undefined
  selected.value = undefined
  startAccess.value = false
  admissionId.value = createdId
  const bed = beds.value.find(b => b.id === bedId)
  if (bed) {
    floor.value = bed.floor
    // Clear old filters so a new stay is visible even under "有空床" or "已退住".
    lastAdmission.value++
  }
  await load()
  if (createdId) {
    await nextTick()
    admissionNotice.value?.scrollIntoView({ block: 'nearest' })
  }
}

let timer: number
function resume() {
  if (!document.hidden && !form.value && !selected.value && !loading.value) void load()
}
onMounted(() => {
  void load()
  if (props.page === 'home') timer = window.setInterval(resume, 12000)
  document.addEventListener('visibilitychange', resume)
})
onBeforeUnmount(() => {
  activeRequest++
  window.clearInterval(timer)
  document.removeEventListener('visibilitychange', resume)
})
</script>

<template>
  <div class="stack desk" :aria-busy="loading">
    <div class="split desk-head">
      <div class="desk-title">
        <h1>{{ heading }}</h1>
        <div v-if="page === 'home' && loaded" class="summary muted">
          <span><Users :size="16"/><b>{{ counts.occupied }}</b> 人在住</span>
          <span class="vacancy"><BedSingle :size="18"/><b>{{ counts.free }}</b> 张空床</span>
        </div>
        <span v-else-if="loaded" class="muted intro">{{ page === 'people' ? '选择档案代查护理，点账号状态办理开通与授权' : '按办理日期查找入住和退住记录' }}</span>
      </div>
      <div class="row actions">
        <button class="reload" title="刷新数据" aria-label="刷新数据" :disabled="loading" @click="load">
          <RefreshCw :size="18" :class="{ spinning: loading }" />
        </button>
        <button v-if="page !== 'events'" class="btn" :disabled="!loaded" @click="form = {}">
          <UserRoundPlus :size="19" />办理入住
        </button>
      </div>
    </div>
    <div v-if="error" role="alert" class="card error">
      {{ error }}{{ loaded ? '，当前显示上次数据' : '' }}
      <button class="link" :disabled="loading" @click="load">重试</button>
    </div>
    <section v-if="recent && !selected && !form" class="admission" ref="admissionNotice" aria-label="入住后可选办理">
      <div class="row">
        <CheckCircle2 :size="21" aria-hidden="true"/>
        <div>
          <strong role="status">{{ recent.name }} 已入住 {{ recent.bed }} 床</strong>
          <p v-if="recent.elderAccountStatus === 'UNISSUED'">已为长者保留个人账号，尚未发码。可现在核验发码，或稍后在长者档案筛选“待发码”。</p>
          <p v-else-if="recent.elderAccountStatus === 'NONE'">尚未开户，不影响入住和护理。可稍后在长者档案补办。</p>
          <p v-else>已沿用原账号，原有状态不变。家属查阅需按本次入住重新授权。</p>
        </div>
      </div>
      <div class="row">
        <button class="link" @click="admissionId = undefined">稍后办理</button>
        <button class="btn" @click="openAccess(recent)">账号与授权</button>
      </div>
    </section>
    <div v-if="!loaded && loading" role="status" class="card empty">正在读取院内数据…</div>
    <template v-if="loaded">
      <Rooms v-if="page === 'home'" :key="'rooms-' + lastAdmission" v-model:floor="floor" :beds="beds" @choose="choose" />
      <Directory v-else :key="'directory-' + lastAdmission" :events="page === 'events'" :people="people" :visits="visits"
        @select="selected = $event" @access="openAccess" />
    </template>
    <Register v-if="form" :beds="beds" :nurses="nurses" :people="people" :initial="form" :loading="loading" :load-error="error"
      @close="close" @refresh="load" />
    <Details v-if="selected" :stay="selected" :visits="visits" :start-access="startAccess" @close="close" @readmit="returnVisit" />
  </div>
</template>

<style scoped>
.desk { min-width: 0; grid-template-columns: minmax(0, 1fr); }
.desk-head { flex-wrap: wrap; }
.desk-title { display: flex; flex-wrap: wrap; align-items: center; gap: 5px 16px; }
.summary, .intro { font-size: 14px; }
.summary, .summary span { display: inline-flex; align-items: center; gap: 5px; }
.summary { gap: 14px; }
@media(min-width:761px) {
  .summary { background:#e7efe7; padding:5px 13px; border-radius:10px; gap:12px; }
  .vacancy { border-color:#c5d6cd }
}
.summary b { font-size: 17px; color: var(--ink); }
.vacancy, .vacancy b { color: var(--g); }
.vacancy { border-left: 1px solid var(--line); padding-left: 14px; }
.actions { gap: 8px; }
.reload { color: var(--sub); border: 1px solid var(--line); border-radius: 50%; width: 42px; height: 42px; background: white; display: grid; place-items: center; }
.reload { transition: color .16s, background .16s, border-color .16s; }
.reload:hover { color: var(--g); background: var(--soft); }
.actions .btn { white-space: nowrap; }
.admission { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 6px 16px;
  color: var(--strong); background: var(--soft); border: 1px solid #bfdcca; border-radius: 16px;
  padding: 12px 16px; scroll-margin-block-start: 112px; overflow-wrap: anywhere; }
.admission p { font-size: 14px; color: var(--sub); margin-top: 2px; }
.admission .row:last-child { margin-left: auto; gap: 14px; flex-wrap: wrap; }
.admission button { padding: 6px 12px; min-height: 42px; font-size: 15px; }
.admission .link { padding-inline: 0; }
@media (prefers-reduced-motion: no-preference) {
  .admission { animation: appear .2s var(--ease); }
  .spinning { animation: spin 1s linear infinite; }
  @keyframes spin { to { transform: rotate(360deg); } }
}
@media (max-width: 630px) {
  .desk-head { align-items: start; gap: 9px; }
  .desk-title { display: contents; }
  .desk-title h1 { font-size: 23px; align-self: center; }
  .summary, .intro { flex-basis: 100%; order: 3; }
  .actions .btn { padding-inline: 12px; }
}
@media (max-width: 364px) {
  .actions { gap: 5px; }
  .actions .btn { font-size: 14px; padding-inline: 9px; }
  .actions .btn svg { display: none; }
}
@media (max-height: 500px) and (orientation: landscape) {
  .desk { gap: 10px; }
  .desk-head h1 { font-size: 22px; }
}
</style>
