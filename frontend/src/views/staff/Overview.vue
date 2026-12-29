<script setup lang="ts">
import { computed } from 'vue'
import { Users, BedDouble, ClipboardCheck, ChevronRight, ArrowUpRight, MessageSquareText } from 'lucide-vue-next'
import type { CareOverview, Bed } from '../../types'

const props = defineProps<{ beds: Bed[]; totals: CareOverview; today: string; supervisor: boolean }>()
defineEmits<{ navigate: [page: string] }>()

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
const pending = computed(() => props.totals.pending)
const stats = computed(() => [
  { title: '在住长者', icon: Users, count: occupied.value, unit: '人', page: 'people' },
  { title: '可用床位', icon: BedDouble, count: props.beds.length - occupied.value, unit: '床', page: 'rooms' },
  { title: '今日护理', icon: ClipboardCheck, count: week.value[6].count, unit: '次', page: 'records' },
])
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
    <div class="stats">
      <button class="stat rate" @click="$emit('navigate', 'rooms')">
        <span>入住率</span>
        <span><strong>{{ beds.length ? percent.toFixed(1) : '—' }}</strong><small>%</small></span>
        <svg class="meter" viewBox="0 0 68 68" aria-hidden="true">
          <circle cx="34" cy="34" r="28" fill="none" stroke="#ffffff38" stroke-width="7"/>
          <circle class="ring" cx="34" cy="34" r="28" fill="none" stroke="#bfeacc" stroke-linecap="round"
            stroke-width="7" pathLength="100" :stroke-dasharray="percent + ' 100'" transform="rotate(-90 34 34)" />
          <path d="M27 41c-3-11 6-14 16-16-1 10-3 17-12 17M26 45l11-12" stroke="#eef6e1" stroke-linecap="round" stroke-width="2.2" fill="none"/>
        </svg>
      </button>
      <button v-for="item in stats" :key="item.title" class="stat" @click="$emit('navigate', item.page)">
        <span class="metric"><component :is="item.icon" :size="18"/>{{ item.title }}</span>
        <ArrowUpRight class="arrow" :size="18" aria-hidden="true"/>
        <span><strong>{{ item.count }}</strong><small>{{ item.unit }}</small></span>
      </button>
    </div>
    <button class="follow" v-if="supervisor && pending" @click="$emit('navigate', 'records')">
      <MessageSquareText :size="19"/><span>有 {{ pending }} 条护理异议待主管复核</span>
      <ChevronRight :size="17"/>
    </button>
    <div class="charts">
      <section class="card distribution">
        <div class="split">
          <h2>各楼层入住情况</h2>
          <button class="link" @click="$emit('navigate', 'rooms')">床位管理<ChevronRight :size="16"/></button>
        </div>
        <div class="legend secondary"><span>已入住</span><span>可用</span>共 {{ beds.length }} 床</div>
        <div class="floor-list">
          <div v-for="row in floors" :key="row.floor" class="floor">
            <div class="split">
              <strong>{{ row.floor }} 楼</strong>
              <span class="secondary">{{ row.used }} / {{ row.beds.length }} 床 <b>空余 {{ row.free }}</b></span>
            </div>
            <div v-if="row.beds.length <= 48" class="strip" aria-hidden="true">
              <i v-for="bed in row.beds" :key="bed.id" :class="{taken:bed.state === 'OCCUPIED'}"
                :title="bed.label + (bed.state === 'FREE' ? ' 可用' : ' 已入住')"></i>
            </div>
            <progress v-else :value="row.used" :max="row.beds.length" :aria-label="row.floor + '楼已入住床位'"></progress>
          </div>
        </div>
        <p class="empty" v-if="!floors.length">本院区尚未设置床位</p>
      </section>
      <section class="card trend">
        <div class="split"><h2>护理记录趋势</h2><span class="secondary">近 7 天</span></div>
        <p class="secondary">累计 {{ total }} 次 · 按实际护理日统计</p>
        <div class="columns">
          <div v-for="d in week" :key="d.date" :title="d.date + ' · ' + d.count + ' 次'">
            <b>{{ d.count }}</b>
            <div class="bar" :style="{height: (115 * d.count / max) + 'px'}"></div>
            <small>{{ d.date === today ? '今天' : d.date.slice(5).replace('-', '/') }}</small>
          </div>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.overview{container-type:inline-size;display:grid;gap:var(--gap)}
.stats,.charts{display:grid;grid-template-columns:1.14fr repeat(3,minmax(0,1fr));gap:14px}
.stat{position:relative;display:grid;grid-template-columns:minmax(0,1fr);gap:14px;padding:21px 23px;background:var(--paper);border:1px solid var(--line);border-radius:var(--rad);text-align:left;color:var(--sub);font-size:15px;box-shadow:0 2px 4px #14392904}
.metric,.follow,.legend,.legend span{display:flex;align-items:center;gap:8px}
.metric svg{color:var(--accent,var(--g));width:29px;height:29px;padding:5px;background:var(--tile,var(--soft));border-radius:9px}
.stat:nth-child(3){--accent:#396885;--tile:#e4f1fa}
.stat:nth-child(4){--accent:#a35a21;--tile:#fbefd9}
.stat:not(.rate){background:linear-gradient(124deg,#fff 56%,var(--tile,#ebf6ef) 165%)}
.stat .metric{font-weight:550;color:#425d54}
@container(max-width:395px){.metric svg{width:22px;height:22px;padding:3px}}
.arrow{position:absolute;right:16px;top:23px;color:#93a59d}
.stat strong{font-weight:650;color:var(--ink);font-size:clamp(29px,3.2vw,38px);letter-spacing:-1px;line-height:1.14}
.stat small{font-size:14px;margin-left:6px}
.rate{color:#e4f3ea;border:0;background:radial-gradient(ellipse at 87% 120%,#31866e,transparent 70%),linear-gradient(120deg,#123e37,#176050)}
.rate strong{color:white}
.meter{position:absolute;right:7%;width:min(28%,76px);top:50%;transform:translateY(-50%)}
.follow{border:1px solid #eddcc2;background:#fff6e5;color:#814813;border-radius:14px;padding:12px 16px;font-weight:550;text-align:left}
.follow span{flex:1}
.charts{grid-template-columns:repeat(2,minmax(0,1fr));gap:var(--gap)}
.charts .card{padding:24px}
.charts h2{font-size:19px}
.split .link{gap:2px;font-size:14px}
.legend,.trend p{margin-top:7px}
.legend{gap:14px;flex-wrap:wrap}
.legend span{gap:6px}
.legend span:before{content:"";display:block;width:9px;height:9px;background:#deebe3;border-radius:3px}
.legend span:first-child:before,.strip .taken{background:#388267}
.distribution,.trend{display:flex;flex-direction:column}
.floor-list{flex:1;display:grid;gap:16px;align-content:space-evenly;margin-top:18px}
.floor strong{font-weight:650}
.floor b{color:var(--g);font-weight:600;display:inline-block;margin-left:16px}
.strip{display:flex;gap:3px;height:13px;margin-top:8px}
.strip i{flex:1;min-width:0;background:#deebe3;border-radius:3px}
progress{height:12px;width:100%;accent-color:var(--g)}
.columns{position:relative;display:grid;grid-template-columns:repeat(7,minmax(0,1fr));flex:1;margin-top:26px;align-items:end;text-align:center;font-size:14px}
.columns:before{content:"";position:absolute;inset:0 0 25px;pointer-events:none;background:repeating-linear-gradient(to top,var(--line) 0 1px,transparent 1px 38px)}
.columns>div{position:relative}
.columns small{color:var(--sub);white-space:nowrap}
.bar{width:56%;max-width:34px;background:linear-gradient(#92c6af,#d5e8dc);margin:6px auto 4px;border-radius:6px 6px 0 0}
.columns div:last-child>.bar,.columns>div:hover .bar{background:linear-gradient(#2c876d,#11553f)}
.columns div:last-child{color:var(--g)}
@media(prefers-reduced-motion:no-preference){
  .stat{transition:transform .23s,border-color .23s,box-shadow .23s}
  .stat:hover{transform:translateY(-2px);border-color:#a5c7b5;box-shadow:0 7px 14px #153f300b}
  .ring{animation:fill-meter .75s cubic-bezier(.22,.66,.22,1)}
  .bar,.strip{transform-origin:bottom center;animation:grow .5s cubic-bezier(.22,.66,.22,1);transition:background-color .2s,height .4s}
  .strip{transform-origin:left center;animation-name:spread}
  @keyframes fill-meter{from{stroke-dasharray:0 100}}
  @keyframes grow{from{transform:scaleY(.1)}}
  @keyframes spread{from{transform:scaleX(.85);opacity:.25}}
}
@container(max-width:900px){
  .stats{gap:10px}
  .stat,.charts .card{padding:16px}
  .arrow{display:none}
}
@container(max-width:705px){
  .stats{grid-template-columns:repeat(2,minmax(0,1fr))}
  .charts{grid-template-columns:minmax(0,1fr)}
  .stat{padding:15px;gap:8px}
  .charts h2{font-size:18px}
  .strip{height:11px;gap:2px}
  .floor-list{gap:14px}
  .floor strong,.stat{font-size:14px}
  .columns small{font-size:12px}
}
@container(max-width:395px){
  .stat strong{font-size:26px}
  .stat{padding:12px 13px}
  .meter{width:25%;right:6%}
}
@container(max-width:318px){
  .meter{display:none}
  .columns{font-size:12px}
  .metric svg{display:none}
}
@media(max-height:520px) and (orientation:landscape){.stat{padding-block:12px;gap:5px}.meter{width:48px}}
</style>
