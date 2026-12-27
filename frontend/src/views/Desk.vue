<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { BedSingle, RefreshCw, UserRoundPlus, Users } from 'lucide-vue-next'
import { api, toast } from '../api'
import type { Bed, Me, Staff, Stay } from '../types'
import Rooms from './desk/Rooms.vue'
import Directory from './desk/Directory.vue'
import Register from './desk/Register.vue'
import Details from './desk/Details.vue'
import { latestVisits } from './desk/people'

const props = defineProps<{ me: Me; page: string }>()
const heading = computed(() => props.page === 'home' ? '房间床位' : props.page === 'people' ? '长者档案' : '入退住记录')
const beds = ref<Bed[]>([])
const visits = ref<Stay[]>([])
const nurses = ref<Staff[]>([])
const people = computed(() => latestVisits(visits.value))
const selected = ref<Stay>()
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

function close(bedId?: number) {
  form.value = undefined
  selected.value = undefined
  const bed = beds.value.find(b => b.id === bedId)
  if (bed) {
    floor.value = bed.floor
    // Clear old filters so a new stay is visible even under "有空床" or "已退住".
    lastAdmission.value++
  }
  void load()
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
        <span v-else-if="loaded" class="muted intro">{{ page === 'people' ? '按姓名查档，选择入住单代查护理' : '按办理日期查找入住和退住记录' }}</span>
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
    <div v-if="!loaded && loading" role="status" class="card empty">正在读取院内数据…</div>
    <template v-if="loaded">
      <Rooms v-if="page === 'home'" :key="'rooms-' + lastAdmission" v-model:floor="floor" :beds="beds" @choose="choose" />
      <Directory v-else :key="'directory-' + lastAdmission" :events="page === 'events'" :people="people" :visits="visits" @select="selected = $event" />
    </template>
    <Register v-if="form" :beds="beds" :nurses="nurses" :people="people" :initial="form" :loading="loading" :load-error="error"
      @close="close" @refresh="load" />
    <Details v-if="selected" :stay="selected" :visits="visits" @close="close" @readmit="returnVisit" />
  </div>
</template>

<style scoped>
.desk { min-width: 0; grid-template-columns: minmax(0, 1fr); }
.desk-head { flex-wrap: wrap; }
.desk-title { display: flex; flex-wrap: wrap; align-items: center; gap: 5px 16px; }
.summary, .intro { font-size: 14px; }
.summary, .summary span { display: inline-flex; align-items: center; gap: 5px; }
.summary { gap: 14px; }
.summary b { font-size: 17px; color: var(--ink); }
.vacancy, .vacancy b { color: var(--g); }
.vacancy { border-left: 1px solid var(--line); padding-left: 14px; }
.actions { gap: 8px; }
.reload { color: var(--sub); border: 1px solid var(--line); border-radius: 50%; width: 42px; height: 42px; background: white; display: grid; place-items: center; }
.reload { transition: color .16s, background .16s, border-color .16s; }
.reload:hover { color: var(--g); background: var(--soft); }
.actions .btn { white-space: nowrap; }
@media (prefers-reduced-motion: no-preference) {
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
