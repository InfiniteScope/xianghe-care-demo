<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount, ref } from 'vue'
import { BedSingle, ChevronRight, DoorOpen, Plus, Search, List, LayoutGrid, ArrowUpRight } from 'lucide-vue-next'
import type { Bed } from '../../types'
import PageState from '../../components/PageState.vue'
import { codeOf } from './people'

const props = defineProps<{ beds: Bed[]; floor: number; stale:boolean }>()
const emit = defineEmits<{ choose: [bed: Bed]; 'update:floor': [floor: number] }>()
const query = ref('')
const input = ref<HTMLInputElement>()
const dense = ref(false)
const occupancy = computed(()=>{
  const occupied = props.beds.filter(b=>b.state==='OCCUPIED').length
  const away = props.beds.filter(b=>b.away).length
  const free = props.beds.filter(b=>b.state==='FREE').length
  return { occupied, free, away, rate:props.beds.length ? (100 * occupied/props.beds.length).toFixed(1) : '0.0' }
})
function selectAll(filter:string) {
  query.value=''
  allFloors.value=true
  status.value=filter
}
function shortcut(event:KeyboardEvent) {
  if (event.key!=='/' || event.isComposing || event.ctrlKey || event.altKey || event.metaKey ||
      document.querySelector('dialog[open]') || (event.target as HTMLElement)?.closest?.('input,textarea,select,[contenteditable]')) return
  event.preventDefault()
  input.value?.focus()
}
onMounted(()=>window.addEventListener('keydown',shortcut))
onBeforeUnmount(()=>window.removeEventListener('keydown',shortcut))
const status = ref('')
const allFloors = ref(false)
const search = computed(() => query.value.normalize('NFKC').trim().toLowerCase())
const filtering = computed(() => !!(search.value || status.value || allFloors.value))
const filters = [
  { id: '', title: '全部' }, { id: 'FREE', title: '有空床' },
  { id: 'OCCUPIED', title: '有入住' }, { id:'AWAY', title:'外出中' }
]

const floors = computed(() => {
  const byFloor = new Map<number, number>()
  for (const bed of props.beds) {
    byFloor.set(bed.floor, (byFloor.get(bed.floor) ?? 0) + Number(bed.state === 'FREE'))
  }
  return [...byFloor].sort(([a], [b]) => a - b)
})

const rooms = computed(() => {
  const byRoom = new Map<string, { room: string; floor: number; list: Bed[]; free: number }>()
  for (const bed of props.beds) {
    if (!allFloors.value && bed.floor !== props.floor) continue
    const key = bed.floor + '/' + bed.room
    const row = byRoom.get(key) ?? { room: bed.room, floor: bed.floor, list: [] as Bed[], free: 0 }
    byRoom.set(key, row)
    if (bed.state === 'FREE') row.free++
    if (status.value==='AWAY' ? !bed.away : status.value && bed.state !== status.value) continue
    if (search.value && ![bed.label, bed.room, bed.personName, bed.personId ? codeOf(bed.personId) : '']
      .some(value => value?.normalize('NFKC').toLowerCase().includes(search.value))) continue
    row.list.push(bed)
  }
  return [...byRoom.values()].filter(row => row.list.length)
    .sort((a,b) => a.floor-b.floor || a.room.localeCompare(b.room))
    .map(row => ({ ...row, list: row.list.sort((a,b) => a.label.localeCompare(b.label)) }))
})
const matches = computed(() => rooms.value.reduce((total,room) => total + room.list.length, 0))

function showFloor(floor: number) {
  allFloors.value = false
  emit('update:floor', floor)
}
function clearFilters() {
  allFloors.value = false
  query.value = ''
  status.value = ''
}

function label(bed: Bed) {
  if (bed.state === 'OCCUPIED') return (bed.personName || '已入住')+(bed.away?' · 外出保床':'')
  return '空床 · 入住'
}
</script>

<template>
  <section v-if="beds.length" class="summary card" aria-label="全院床位概况">
    <div class="rate">
      <span>全院入住率</span>
      <strong>{{ occupancy.rate }}<small>%</small></strong>
      <div class="bar" aria-hidden="true"><div :style="{width:occupancy.rate+'%'}"></div></div>
    </div>
    <button v-for="item in [
      {key:'FREE',label:'可用空床',total:occupancy.free,unit:'张'},
      {key:'OCCUPIED',label:'在住长者',total:occupancy.occupied,unit:'人'},
      {key:'AWAY',label:'其中外出保床',total:occupancy.away,unit:'人'}
    ]" :key="item.key" type="button" :data-filter="item.key" :aria-label="'查看全院'+item.label+'，'+item.total+item.unit"
      :aria-pressed="allFloors && !query && status===item.key" @click="selectAll(item.key)">
      <span>{{ item.label }}<ArrowUpRight :size="15" aria-hidden="true"/></span>
      <strong>{{ item.total }}<small>{{ item.unit }}</small></strong>
    </button>
  </section>
  <section v-if="beds.length" class="card filters" aria-label="筛选房间">
    <div class="floors" role="group" aria-label="选择楼层">
      <button :aria-pressed="allFloors" @click="allFloors = true">全院</button>
      <button v-for="[num, count] in floors" :key="num" :aria-pressed="!allFloors && floor === num" @click="showFloor(num)">
        {{ num }} 楼 <small>{{ count }} 空</small>
      </button>
    </div>
    <div class="states" role="group" aria-label="床位状态">
      <button v-for="f in filters" :key="f.id" :aria-pressed="status === f.id" @click="status = f.id; if (f.id==='AWAY') allFloors = true">
        {{ f.title }}
      </button>
    </div>
    <label class="search">
      <Search :size="18" />
      <input ref="input" aria-keyshortcuts="/" v-model="query" type="search" aria-label="查找房号、床号、姓名或档案号" placeholder="房号、床号、姓名或档案号"
        @input="allFloors = !!($event.target as HTMLInputElement).value.trim()" @keydown.esc="clearFilters">
      <kbd v-if="!query" aria-hidden="true">/</kbd>
    </label>
    <button class="density" type="button" aria-label="紧凑列表" :title="dense?'切回房间卡片':'紧凑列表'" :aria-pressed="dense" @click="dense=!dense">
      <LayoutGrid v-if="dense" :size="19"/><List v-else :size="20"/>
    </button>
  </section>
  <div v-if="beds.length && filtering" class="result split">
    <span role="status">{{ allFloors ? '全院' : floor + ' 楼' }}匹配 {{ rooms.length }} 间房、{{ matches }} 张床</span>
    <button class="link" @click="clearFilters">清除筛选</button>
  </div>
  <TransitionGroup v-if="rooms.length" name="doors" tag="div" class="room-grid" :class="{dense}">
    <section v-for="room in rooms" :key="room.floor + '/' + room.room" class="room card" :class="{ available: room.free }">
      <div class="split">
        <h3 class="row"><DoorOpen :size="19" />{{ room.room }} 室</h3>
        <span v-if="filtering" class="capacity">{{ room.floor }} 楼 · {{ room.list.length }} 床匹配</span>
        <span v-else class="capacity" :class="{ free: room.free }">{{ room.free ? room.free + ' 床可用' : '已满' }}</span>
      </div>
      <button v-for="bed in room.list" :key="bed.id" :disabled="stale" :class="['bed', bed.state, {away:bed.away}]"
        :aria-label="bed.label + ' 床，' + label(bed)" @click="emit('choose', bed)">
        <BedSingle :size="20" />
        <span>{{ bed.label.split('-').pop() }} 床</span>
        <strong>{{ label(bed) }}</strong>
        <ChevronRight v-if="bed.state === 'OCCUPIED'" class="muted" :size="17" />
        <Plus v-else :size="17" />
      </button>
    </section>
  </TransitionGroup>
  <PageState v-else-if="beds.length" state="empty" title="没有符合条件的床位" hint="请调整楼层、状态或关键词。" action="清除全部条件" @retry="clearFilters"/>
  <PageState v-else state="empty" title="本院暂无床位" hint="请联系院方管理员添加房间。"/>
</template>

<style scoped>
.summary{display:grid;grid-template-columns:1.2fr repeat(3,1fr);align-items:stretch;padding:0;overflow:hidden}
.summary>button,.rate{display:grid;text-align:left;align-content:center;gap:4px;padding:14px clamp(12px,2.1vw,30px)}
.summary>button{border-left:1px solid var(--line)}
.summary>button:is(:hover,[aria-pressed=true]){background:var(--soft)}
.summary>button:focus-visible{outline-offset:-4px}
.summary span{display:flex;gap:6px;align-items:center;font-size:14px;color:var(--sub)}
.summary strong{font-size:28px;line-height:1.25;letter-spacing:-.015em}
.summary small{font-size:14px;margin-left:6px;font-weight:500}
.summary [data-filter=FREE] strong{color:var(--g)}
.summary [data-filter=AWAY] strong{color:var(--accent)}
.rate{grid-template-columns:auto 1fr;align-items:center;gap:4px 16px;background:linear-gradient(112deg,#e2f2e6,#f4f8ef)}
.rate span{grid-column:1/-1}
.bar{height:6px;border-radius:8px;background:#cfdfd3;overflow:hidden;min-width:44px}
.bar div{height:100%;background:var(--g);border-radius:8px;transition:width .3s var(--ease)}
.filters .density{display:grid;place-items:center;border:1px solid var(--line);border-radius:var(--radius-sm);width:44px;padding:0}
.search kbd{position:absolute;right:10px;top:50%;transform:translateY(-50%);pointer-events:none;color:var(--sub);border:1px solid var(--line);border-radius:5px;padding:1px 6px;font:14px var(--sans)}
.search:focus-within kbd{display:none}
.room-grid.dense {grid-template-columns:1fr;gap:6px}
.dense .room{display:grid;grid-template-columns:minmax(135px, .75fr) repeat(2,minmax(0,1fr));gap:8px 14px;align-items:center;padding:8px 16px;border-radius:var(--radius-md)}
.dense .room .split{flex-wrap:wrap;gap:4px}
.dense .room h3{font-size:16px}
.dense .bed{min-height:42px}
@media(max-width:840px) {
  .summary>button,.rate{padding:12px}
  .rate{display:grid;grid-template-columns:1fr}
  .bar{display:none}
  .dense .room{grid-template-columns:110px minmax(0,1fr)}
  .dense .bed{grid-column:2}
  .dense .room .split{grid-row:1/3;justify-content:center}
}
@media(max-width:600px) {
  .summary{grid-template-columns:1fr 1fr;gap:0}
  .summary strong{font-size:23px}
  .summary>button,.rate{padding:9px 13px;gap:1px}
  .summary>button:nth-child(n+3){border-top:1px solid var(--line)}
  .summary>button:nth-child(3){border-left:none}
  .summary span{font-size:13px}
  .dense .room{grid-template-columns:68px minmax(0,1fr);gap:6px;padding:9px}
  .dense h3 svg,.dense .capacity::before{display:none}
  .dense .room .capacity{font-size:12px;padding:3px}
  .dense .bed{gap:5px;padding:7px}
  .search kbd{display:none}
}
@media(max-height:500px) and (orientation:landscape) {
  .summary{display:none}
}
.result { color:var(--sub); font-size:15px; padding-inline:4px; gap:8px; flex-wrap:wrap }
.result button { min-height:40px }
.filters { display: flex; align-items: center; flex-wrap: wrap; gap: 10px 16px; padding: 12px 16px; }
.floors, .states { display: flex; gap: 3px; flex-wrap: wrap; align-items: center; }
.filters button { color: var(--sub); padding: 0 13px; min-height: 42px; font-weight: 600; border-radius: 11px; }
.floors small { font-size: 13px; padding-left: 3px; }
.filters button:is(:hover, [aria-pressed=true]) { color: var(--g); background: var(--soft); }
.floors button[aria-pressed=true] { background: var(--g); color: white; }
.search { position: relative; flex: 1 1 210px; }
.search svg { position: absolute; top: 50%; left: 12px; transform: translateY(-50%); color: var(--sub); }
.search input[type=search]:not([type=checkbox]) { padding-left: 38px; min-height: 42px; }
.room-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 232px), 1fr)); gap: 15px; }
.room { display: flex; flex-direction: column; gap: 9px; padding: 16px; }
.room h3 { gap: 8px; font-size:17px; letter-spacing:.02em; }
.room h3 svg { color: #538574; width:21px; height:21px; }
.room span { font-size: 14px; }
.bed { display: grid; grid-template-columns: auto auto minmax(0,1fr) auto; gap: 9px; align-items: center; padding: 8px 12px; text-align: left; border-radius: 12px; min-height: 47px; border: 1px solid transparent; color: #436256; background: #f2f6f4; }
.bed strong { min-width: 0; overflow-wrap: anywhere; font-size: 15px; }
.bed.FREE { color:#086849; border:1px dashed #5e9d83; background:#e7f5eb }
.bed.away { color:#7d4b14; background:#fff4e1; border-color:#ead2ab }
.capacity { display: inline-flex; align-items: center; gap: 6px; color: var(--sub); }
.capacity::before { content: ''; width: 7px; height: 7px; background: #c4cec9; border-radius: 50%; }
.capacity.free { color:var(--g); font-weight:600; background:#def0e2; padding:3px 9px; border-radius:20px; font-size:13px }
.capacity.free::before { background: #3a9c73; }
.room.available {
  border-color:#a9ccba; background:linear-gradient(155deg,#f0f8f0,#fff 68%);
}
.room.available h3 svg { color:var(--g) }
.bed.FREE:hover { background:#d7efdf }
.bed.OCCUPIED:hover { background:#eaf0ed }
.floors button[aria-pressed=true] { box-shadow:0 3px 8px #09544023 }
@media(min-width:1050px){.states{border-left:1px solid var(--line);padding-left:12px}}
.room { transition: border-color .2s, box-shadow .2s; }
.room:hover { box-shadow: 0 6px 19px #173e340c; }
.bed, .filters button { transition: border-color .15s, background .15s, transform .15s; }
.bed:active, .filters button:active { transform: scale(.98); }
.bed svg:last-child { transition: transform .18s; }
.bed.OCCUPIED:hover svg:last-child { transform: translateX(2px); }
.bed.FREE:hover svg:last-child { transform: scale(1.15); }
@media(prefers-reduced-motion:no-preference) {
  .doors-enter-active, .doors-move { transition: opacity .16s, transform .18s; }
  .doors-enter-from { opacity: 0; transform: translateY(4px); }
}
.bed:enabled:hover { border-color: var(--g); }
@media (min-width: 520px) and (max-width: 1000px) {
  .room-grid { gap: 12px; grid-template-columns: repeat(auto-fill, minmax(215px, 1fr)); }
  .room { padding: 13px; border-radius: 16px; }
  .bed { padding-inline: 9px; gap: 7px; }
  .filters { padding-inline: 10px; gap: 9px; }
  .filters button { padding-inline: 9px; font-size: 14px; }
  .search { flex-basis: 184px; }
}
@media (max-width: 519px) {
  .filters { gap: 7px; padding: 10px; }
  .floors, .states { width: 100%; }
  .filters .density{flex:0 0 44px}
  .filters button { flex: 1; padding-inline: 4px; font-size: 14px; white-space: nowrap; }
  .floors { flex-wrap: nowrap; overflow-x: auto; }
  .room-grid { gap: 12px; grid-template-columns: minmax(0, 1fr); }
}
@media (max-height: 500px) and (orientation: landscape) {
  .filters { padding: 6px 9px; border-radius: 15px; }
  .room-grid { gap: 10px; }
  .room { padding: 9px 12px; gap: 6px; }
  .room h3 { font-size: 16px; }
  .bed { min-height: 42px; }
}
</style>
