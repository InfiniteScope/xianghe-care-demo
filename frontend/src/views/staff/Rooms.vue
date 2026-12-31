<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { BedSingle, DoorOpen, Search } from 'lucide-vue-next'
import type { Bed } from '../../types'
import Modal from '../../components/Modal.vue'
import { numberOf, useSave } from './common'

const props = defineProps<{ beds: Bed[]; intent?: string }>()
const emit = defineEmits<{ refresh: [] }>()
const query = ref('')
const filter = ref(props.intent === 'free' ? 'FREE' : 'all')
const floors = computed(() => [...new Set(props.beds.map(b => b.floor))].sort((a, b) => a - b))
const initialFloor = Number(props.intent?.match(/^floor:(\d+)$/)?.[1])
const floor = ref(props.intent === 'free' ? 0 : floors.value.includes(initialFloor) ? initialFloor : floors.value[0] ?? 1)
const selected = ref<Bed>()
const adding = ref(false)
const door = ref('')
const count = ref(2)
const chosenFloor = ref(1)
const statuses = { FREE: '可用', OCCUPIED: '已入住' }
const rooms = computed(() => {
  const grouped = new Map<string, Bed[]>()
  for (const b of props.beds) {
    if (floor.value && b.floor !== floor.value) continue
    const existing = grouped.get(b.room)
    if (existing) existing.push(b)
    else grouped.set(b.room, [b])
  }
  const q = query.value.trim()
  return [...grouped].sort(([a], [b]) => a.localeCompare(b)).map(([room, units]) => ({
    room, units, free: units.filter(b => b.state === 'FREE').length,
  })).filter(r => r.units.some(b => (filter.value === 'all' || b.state === filter.value)
    && (!q || b.label.includes(q) || b.personName?.includes(q))))
})

watch(floor, () => { query.value = ''; filter.value = 'all' })

const { saving, error, submit } = useSave(() => {
  adding.value = false
  query.value = ''
  filter.value = 'all'
  floor.value = chosenFloor.value
  emit('refresh')
})

function create() {
  error.value = ''
  door.value = ''
  count.value = 2
  chosenFloor.value = floor.value
  adding.value = true
}
function save() {
  if (!/^[1-9]\d{2}$/.test(door.value) || Number(door.value[0]) !== chosenFloor.value) {
    error.value = '请填写三位房号，第一位应为楼层号。'
    return
  }
  submit('/rooms', { floor: chosenFloor.value, room: door.value, beds: count.value }, '已新增' + door.value + '室')
}

defineExpose({ create })
</script>

<template>
  <div class="stack">
    <section class="card">
      <div class="staff-tools">
        <div class="floors" role="group" aria-label="选择楼层">
          <button :aria-pressed="floor === 0" @click="floor = 0">全部楼层</button>
          <button v-for="f in floors" :key="f" :aria-pressed="f === floor" @click="floor = f">
            {{ f }} 楼 <small>{{ beds.filter(b => b.floor === f && b.state === 'FREE').length }} 空</small>
          </button>
        </div>
        <label class="staff-search">
          <Search :size="18"/>
          <input type="search" :aria-label="floor ? '搜索本层房间' : '搜索全院房间'" v-model="query" placeholder="房间号、床号或长者姓名">
        </label>
      </div>
      <div class="split room-tools">
        <select v-model="filter" aria-label="筛选床位状态">
          <option value="all">全部房间</option>
          <option value="FREE">有可用床位</option>
          <option value="OCCUPIED">有入住</option>
        </select>
        <span class="secondary">本院 {{ beds.length }} 床 · 可用 {{ beds.filter(b => b.state === 'FREE').length }} 床</span>
      </div>
    </section>
    <div class="rooms">
      <section class="card room" v-for="r in rooms" :key="r.room">
        <header class="split">
          <h3 class="row"><DoorOpen :size="18"/>{{ r.room }} 室</h3>
          <span class="secondary">{{ r.free ? r.free + ' 床可用' : '暂无空床' }}</span>
        </header>
        <button v-for="bed in r.units" :key="bed.id" :class="['unit', bed.state]" @click="selected = bed">
          <BedSingle :size="19"/><span>{{ bed.label.split('-').pop() }} 床</span>
          <strong>{{ bed.personName || statuses[bed.state] }}</strong>
        </button>
      </section>
    </div>
    <p v-if="!rooms.length" class="card empty">没有符合条件的房间</p>

    <Modal v-if="selected" :title="selected.label + ' 床'" @close="selected = undefined">
      <div class="stack">
        <h3>{{ statuses[selected.state] }}</h3>
        <p v-if="selected.state === 'OCCUPIED'">
          {{ selected.personName }} <span v-if="selected.personId">{{ numberOf(selected.personId) }}</span>
        </p>
        <p v-else>前台可在办理入住时选择该床位。</p>
      </div>
    </Modal>
    <Modal v-if="adding" title="新增房间" @close="!saving && (adding = false)">
      <form class="stack" @submit.prevent="save" @input="error = ''">
        <label class="field">楼层
          <select v-model.number="chosenFloor" required>
            <option v-for="floorNo in 9" :key="floorNo" :value="floorNo">{{ floorNo }} 楼</option>
          </select>
        </label>
        <label class="field">房间号
          <input v-model.trim="door" placeholder="三位数字，首位为楼层" inputmode="numeric" maxlength="3" required>
        </label>
        <label class="field">床位数
          <select v-model.number="count" required>
            <option v-for="n in 6" :key="n" :value="n">{{ n }} 床</option>
          </select>
        </label>
        <p v-if="error" class="error" role="alert">{{ error }}</p>
        <button type="submit" class="btn" :disabled="saving">{{ saving ? '正在新增…' : '确认新增' }}</button>
      </form>
    </Modal>
  </div>
</template>

<style scoped>
.floors{display:flex;flex-wrap:wrap;gap:6px;max-width:100%}
.floors button{border-radius:12px;color:var(--sub);font-weight:600;padding:10px 14px;min-height:42px;font-size:15px}
.floors button[aria-pressed=true]{color:#fff;background:var(--g)}
.floors small{font-weight:400;margin-left:4px}
.room-tools{flex-wrap:wrap}
.room-tools select{font-size:15px;max-width:145px}
.rooms{display:grid;grid-template-columns:repeat(auto-fill,minmax(min(100%,244px),1fr));gap:16px;align-items:start}
.room{display:grid;gap:9px}
.room header{margin-bottom:5px}
.room h3 svg{color:var(--g)}
.unit{padding:12px;background:#f1f5f2;display:flex;align-items:center;border-radius:12px;gap:8px;width:100%;text-align:left;font-size:15px}
.unit span{white-space:nowrap}
.unit strong{margin-left:5px}
.unit:hover{outline:1px solid currentColor}
.FREE{background:var(--soft);color:var(--strong)}
@media(prefers-reduced-motion:no-preference){
  .unit{transition:background-color .18s,color .18s,transform .18s ease}
  .unit:active{transform:scale(.985)}
}
@media(max-width:600px){
  .floors{width:100%;gap:2px}
  .floors button{flex:auto;padding:8px;font-size:14px}
  .stack{gap:12px}
  .room-tools select{max-width:126px}
}
</style>
