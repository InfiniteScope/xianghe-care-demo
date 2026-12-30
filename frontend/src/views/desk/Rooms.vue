<script setup lang="ts">
import { computed, ref } from 'vue'
import { BedSingle, ChevronRight, DoorOpen, Plus, Search } from 'lucide-vue-next'
import type { Bed } from '../../types'
import { codeOf } from './people'

const props = defineProps<{ beds: Bed[]; floor: number }>()
const emit = defineEmits<{ choose: [bed: Bed]; 'update:floor': [floor: number] }>()
const query = ref('')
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
      <input v-model="query" type="search" aria-label="查找房号、床号、姓名或档案号" placeholder="房号、床号、姓名或档案号"
        @input="allFloors = !!($event.target as HTMLInputElement).value.trim()" @keydown.esc="clearFilters">
    </label>
  </section>
  <div v-if="beds.length && filtering" class="result split">
    <span role="status">{{ allFloors ? '全院' : floor + ' 楼' }}匹配 {{ rooms.length }} 间房、{{ matches }} 张床</span>
    <button class="link" @click="clearFilters">清除筛选</button>
  </div>
  <TransitionGroup v-if="rooms.length" name="doors" tag="div" class="room-grid">
    <section v-for="room in rooms" :key="room.floor + '/' + room.room" class="room card" :class="{ available: room.free }">
      <div class="split">
        <h3 class="row"><DoorOpen :size="19" />{{ room.room }} 室</h3>
        <span v-if="filtering" class="capacity">{{ room.floor }} 楼 · {{ room.list.length }} 床匹配</span>
        <span v-else class="capacity" :class="{ free: room.free }">{{ room.free ? room.free + ' 床可用' : '已满' }}</span>
      </div>
      <button v-for="bed in room.list" :key="bed.id" :class="['bed', bed.state, {away:bed.away}]"
        :aria-label="bed.label + ' 床，' + label(bed)" @click="emit('choose', bed)">
        <BedSingle :size="20" />
        <span>{{ bed.label.split('-').pop() }} 床</span>
        <strong>{{ label(bed) }}</strong>
        <ChevronRight v-if="bed.state === 'OCCUPIED'" class="muted" :size="17" />
        <Plus v-else :size="17" />
      </button>
    </section>
  </TransitionGroup>
  <div v-else-if="beds.length" class="card empty">
    没有符合条件的床位，请调整楼层、状态或关键词。
  </div>
  <div v-else class="card empty">本院暂无床位，请联系院方管理员添加房间。</div>
</template>

<style scoped>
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
.search input { padding-left: 38px; min-height: 42px; }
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
