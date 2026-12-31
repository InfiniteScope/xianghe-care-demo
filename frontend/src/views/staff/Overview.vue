<script setup lang="ts">
import { computed } from 'vue'
import { Users, BedDouble, ClipboardCheck, ChevronRight, MessageSquareText, CheckCircle2 } from 'lucide-vue-next'
import MetricBand from './MetricBand.vue'
import type { CareOverview, Bed } from '../../types'

const props = defineProps<{ beds: Bed[]; totals: CareOverview; today: string; supervisor: boolean }>()
const emit = defineEmits<{ navigate: [page: string, intent?: string] }>()

const week = computed(() => {
  const counts = new Map(props.totals.days.map(d => [d.date, d.count]))
  const last = Date.parse(props.today + 'T00:00:00Z')
  return Array.from({ length: 7 }, (_, i) => {
    const date = new Date(last - (6 - i) * 86400000).toISOString().slice(0, 10)
    return { date, count: counts.get(date) ?? 0 }
  })
})
const max = computed(() => Math.max(1, ...week.value.map(d => d.count)))
const total = computed(() => week.value.reduce((n, d) => n + d.count, 0))
const occupied = computed(() => props.beds.filter(b => b.state === 'OCCUPIED').length)
const percent = computed(() => props.beds.length ? 100 * occupied.value / props.beds.length : 0)
const stats = computed(() => [
  { action: 'rate', title: '入住率', count: props.beds.length ? percent.value.toFixed(1) : '—', unit: props.beds.length ? '%' : '' },
  { action: 'active', title: '在住长者', icon: Users, count: occupied.value, unit: '人' },
  { action: 'free', title: '可用床位', icon: BedDouble, count: props.beds.length - occupied.value, unit: '床' },
  { action: 'today', title: '今日护理', icon: ClipboardCheck, count: week.value[6].count, unit: '次' },
])
function selectMetric(action: string) {
  if (action === 'today') emit('navigate', 'records', 'day:' + props.today)
  if (action === 'active') emit('navigate', 'people', 'active')
  if (action === 'free') emit('navigate', 'rooms', 'free')
  if (action === 'rate') emit('navigate', 'rooms', 'all')
}
const floors = computed(() => {
  const byFloor = new Map<number, Bed[]>()
  for (const bed of props.beds) {
    const floor = byFloor.get(bed.floor)
    if (floor) floor.push(bed)
    else byFloor.set(bed.floor, [bed])
  }
  return [...byFloor].sort(([a], [b]) => a - b).map(([floor, beds]) => {
    const used = beds.filter(b => b.state === 'OCCUPIED').length
    return { floor, beds, used, free: beds.length - used }
  })
})
</script>

<template>
  <div class="overview">
    <MetricBand :items="stats" :percent @select="selectMetric"/>
    <button v-if="supervisor" data-action="review" class="follow" :class="{ attention: totals.pending }"
      @click="emit('navigate', 'records', 'review')">
      <MessageSquareText v-if="totals.pending" :size="19"/><CheckCircle2 v-else :size="19"/>
      <span>{{ totals.pending ? '有 ' + totals.pending + ' 条护理异议待主管复核' : '暂无护理异议待主管复核' }}</span>
      <strong>查看复核列表</strong><ChevronRight :size="16"/>
    </button>
    <div class="charts">
      <section class="card distribution">
        <div class="split">
          <h2>各楼层入住情况</h2>
          <button class="link" @click="emit('navigate', 'rooms', 'all')">床位管理<ChevronRight :size="16"/></button>
        </div>
        <div class="legend secondary"><span>已入住</span><span>可用</span>共 {{ beds.length }} 床</div>
        <div v-if="floors.length" class="floor-list">
          <button v-for="row in floors" :key="row.floor" class="floor" @click="emit('navigate', 'rooms', 'floor:' + row.floor)">
            <span class="split">
              <strong>{{ row.floor }} 楼</strong>
              <span class="secondary">{{ row.used }} / {{ row.beds.length }} 床 <b>空余 {{ row.free }}</b></span>
            </span>
            <span v-if="row.beds.length <= 48" class="strip" aria-hidden="true">
              <i v-for="bed in row.beds" :key="bed.id" :class="{taken:bed.state === 'OCCUPIED'}"
                :title="bed.label + (bed.state === 'FREE' ? ' 可用' : ' 已入住')"></i>
            </span>
            <progress v-else :value="row.used" :max="row.beds.length" :aria-label="row.floor + '楼已入住床位'"></progress>
          </button>
        </div>
        <p v-else class="empty">本院区尚未设置床位</p>
      </section>
      <section class="card trend">
        <div class="split"><h2>护理记录趋势</h2><span class="secondary">近 7 天</span></div>
        <p class="secondary">累计 {{ total }} 次 · 按实际护理日统计</p>
        <div class="columns">
          <button v-for="d in week" :key="d.date" :data-day="d.date" :title="d.date + ' · ' + d.count + ' 次'"
            :aria-label="d.date + '，查看 ' + d.count + ' 条护理记录'" @click="emit('navigate', 'records', 'day:' + d.date)">
            <b>{{ d.count }}</b>
            <span class="bar" :style="{height: (115 * d.count / max) + 'px'}"></span>
            <small>{{ d.date === today ? '今天' : d.date.slice(5).replace('-', '/') }}</small>
          </button>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.overview{container-type:inline-size;display:grid;gap:var(--gap)}
.follow,.legend,.legend span{display:flex;align-items:center;gap:8px}
.follow{color:var(--strong);text-align:left;font-size:15px;border:1px solid var(--line);background:var(--paper);padding:12px 18px;border-radius:var(--radius-md)}
.follow span{flex:1}
.follow strong{font-size:14px;font-weight:600}
.follow.attention{color:#844817;background:#fff6e8;border-color:#ead6b9}
.follow:hover{border-color:currentColor}
.charts{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:var(--gap)}
.charts .card{padding:22px 24px}
.charts h2{font-size:19px}
.split .link{gap:2px;font-size:14px}
.legend,.trend p{margin-top:7px}
.legend{gap:14px;flex-wrap:wrap}
.legend span{gap:6px}
.legend span:before{content:"";display:block;width:9px;height:9px;background:#dee9e4;border-radius:3px}
.legend span:first-child:before,.strip .taken{background:#26745b}
.distribution,.trend{display:flex;flex-direction:column}
.floor-list{flex:1;display:grid;align-content:space-evenly;gap:4px;margin-top:12px}
.floor{padding:6px 8px;margin-inline:-8px;border-radius:var(--radius-sm)}
.floor:hover{background:var(--bg)}
.floor strong{font-weight:650}
.floor b{color:var(--g);font-weight:600;display:inline-block;margin-left:16px;min-width:60px;text-align:right}
.strip{display:flex;gap:3px;height:12px;margin-top:8px}
.strip i{flex:1;min-width:0;background:#dee9e4;border-radius:3px}
progress{height:12px;width:100%;accent-color:var(--g)}
.columns{position:relative;display:grid;grid-template-columns:repeat(7,minmax(0,1fr));flex:1;margin-top:22px;text-align:center;font-size:14px}
.columns:before{content:"";position:absolute;inset:0 0 25px;pointer-events:none;background:repeating-linear-gradient(to top,var(--line) 0 1px,transparent 1px 38px)}
.columns button{position:relative;display:flex;flex-direction:column;align-items:center;justify-content:flex-end;border-radius:var(--radius-sm)}
.columns button:hover{background:#23795109}
.columns b{font-weight:600;max-width:100%}
.columns small{color:var(--sub);font-size:13px;white-space:nowrap}
.bar{width:52%;max-width:34px;background:#a5c9b9;margin:6px auto 5px;border-radius:5px 5px 0 0}
.columns button:last-child .bar,.columns button:hover .bar{background:var(--g)}
.columns button:last-child,.columns button:last-child small{color:var(--strong);font-weight:650}
@media(prefers-reduced-motion:no-preference){
  .bar,.strip{transform-origin:bottom center;animation:grow .45s var(--ease);transition:background-color .2s,height .4s}
  .strip{transform-origin:left center;animation-name:spread}
  @keyframes grow{from{transform:scaleY(.1)}}
  @keyframes spread{from{transform:scaleX(.85);opacity:.25}}
}
@container(max-width:900px){.charts .card{padding:17px}}
@container(max-width:705px){
  .charts{grid-template-columns:minmax(0,1fr)}
  .charts h2{font-size:18px}
  .strip{height:11px;gap:2px}
  .floor strong,.follow{font-size:14px}
  .follow{padding:11px 12px}
  .columns small{font-size:12px}
}
@container(max-width:425px){.follow strong{display:none}}
@container(max-width:335px){.columns small{font-size:11px}.columns{font-size:12px}.charts h2{font-size:16px}}
</style>
