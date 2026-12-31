<script setup lang="ts">
import { BookOpen, ChevronRight, Footprints, GlassWater, HandHeart, Moon, Sun, Utensils } from 'lucide-vue-next'
import GardenSprig from './GardenSprig.vue'
import type { Summary as Care } from '../../types'
import { localTime } from './dates'

defineProps<{ items: Care[]; elder: boolean; today: boolean; awaitingRecords: boolean }>()
const emit = defineEmits<{ detail: [item: Care] }>()
function styleFor(kind: string) {
  if (/晨|洗/.test(kind)) return { icon: Sun, tone: 'sun' }
  if (/食|餐/.test(kind)) return { icon: Utensils, tone: 'meal' }
  if (/步|行/.test(kind)) return { icon: Footprints, tone: 'walk' }
  if (/休|睡/.test(kind)) return { icon: Moon, tone: 'rest' }
  if (/水|饮/.test(kind)) return { icon: GlassWater, tone: 'water' }
  if (/伴|阅读/.test(kind)) return { icon: BookOpen, tone: 'book' }
  return { icon: HandHeart, tone: 'walk' }
}
</script>

<template>
  <p v-if="!items.length" class="no-entries" role="status">
    <GardenSprig class="twig"/>
    <span v-if="awaitingRecords && elder">护理员登记后，您可以点开记录查看详情，或申请核对。</span>
    <span v-else-if="awaitingRecords">护理员登记后，您可以在这里查看授权范围内的照护摘要。</span>
    <span v-else>这一天暂时没有可查看的记录</span>
  </p>
  <ol v-else :class="elder ? 'large-cards' : 'diary'">
    <li v-for="(item, i) in items" :key="item.id" :style="{ '--order': Math.min(i, 4) }">
      <button class="entry" @click="emit('detail', item)">
        <time :datetime="item.happenedAt">{{ localTime(item.happenedAt) }}</time>
        <span v-if="!elder" class="badge" :class="styleFor(item.kind).tone" aria-hidden="true">
          <component :is="styleFor(item.kind).icon" :size="22" :stroke-width="1.8"/>
        </span>
        <span class="title">
          <strong>{{ item.kind }}</strong>
          <small v-if="elder && item.pending">核对中</small>
          <small v-else-if="!elder && today && i === 0">最新</small>
        </span>
        <span class="note">{{ item.summary }}</span>
        <ChevronRight class="arrow" :size="18" aria-hidden="true"/>
      </button>
    </li>
  </ol>
</template>

<style scoped>
.no-entries {
  display:grid; gap:6px; justify-items:center; margin:24px 0 36px;
  text-align:center; color:#506358; padding:20px 0;
}
.twig { width:95px; transform:rotate(12deg) }
ol { list-style:none; margin:0; padding:0 }
.entry {
  display:grid; align-items:center; position:relative; width:100%; text-align:left; overflow-wrap:anywhere;
  font:inherit; color:var(--ink); min-height:80px; border-radius:14px;
}
time {
  grid-area:time; font:600 1.15em/1.38 "Avenir Next","Segoe UI",system-ui,sans-serif;
  font-variant-numeric:tabular-nums; letter-spacing:.005em; color:#29443c; white-space:nowrap;
}
.title { grid-area:title; display:flex; align-items:center; flex-wrap:wrap; gap:6px 10px; align-self:end }
strong { font-size:1.12em; font-weight:650; color:#153b31; letter-spacing:.015em }
small {
  font-size:.77em; font-weight:600; color:#166248; background:#e5f3eb;
  padding:2px 8px; border-radius:7px; letter-spacing:.04em; white-space:nowrap;
}
.note { grid-area:note; align-self:start; color:#50675c; line-height:1.65; margin-top:4px; text-wrap:pretty }
.arrow { grid-area:arrow; color:#779287 }
.badge {
  grid-area:icon; position:relative; width:var(--medal); height:var(--medal);
  display:grid; place-items:center; border-radius:50%; box-shadow:0 0 0 5px var(--paper);
}
.sun { color:#a5640d; background:#fcf1d8 }
.walk { color:#236a4f; background:#e2f2e7 }
.meal { color:#ad572e; background:#fcebdd }
.rest { color:#66558f; background:#f1edfa }
.water { color:#266b85; background:#e3f1f5 }
.book { color:#98475c; background:#fbebee }
.diary { --medal:44px; --time:56px; --gap-x:17px; padding-top:5px }
.diary .entry {
  grid-template-columns:var(--time) var(--medal) minmax(0,1fr) 18px;
  grid-template-areas:"time icon title arrow" "time icon note arrow";
  column-gap:var(--gap-x); padding:18px 0;
}
.diary li + li .entry::after {
  content:""; height:1px; background:var(--line); position:absolute;
  inset:0 0 auto calc(var(--time) + var(--gap-x) * 2 + var(--medal));
}
.diary .entry::before {
  content:""; position:absolute; inset:0 auto 0 calc(var(--time) + var(--gap-x) + var(--medal) / 2);
  width:1px; background:#d3e2da;
}
.diary li:first-child .entry::before { top:50% }
.diary li:last-child .entry::before { bottom:50% }
.large-cards {
  margin-top:12px; padding:0 var(--pad); border-radius:var(--client-radius);
  background:var(--paper); border:1px solid var(--line); box-shadow:var(--client-shadow);
}
.large-cards li + li { border-top:1px solid var(--line) }
.large-cards .entry {
  grid-template-areas:"time title note arrow"; grid-template-columns:4.3em minmax(5em,.5fr) minmax(0,2fr) 22px;
  gap:8px 1em; padding:1em .15em;
}
.large-cards .title { align-self:center }
.large-cards strong { font-size:1.07em }
.large-cards time { color:var(--g); border-right:1px solid var(--line); font-size:1.08em }
.large-cards .arrow { width:22px; height:22px; color:var(--g) }
.large-cards .note { color:#364e44; margin:0; align-self:center; text-wrap:pretty }
.large-cards small { color:#854e00; background:var(--accent-soft) }
@container(max-width:820px) {
  .large-cards .entry {
    grid-template-columns:auto minmax(0,1fr) 20px; grid-template-areas:"time title arrow" "note note note";
    column-gap:.65em; padding:.85em 0;
  }
  .large-cards time { padding-right:.65em }
}
@container(max-width:630px) {
  .diary { --medal:37px; --time:47px; --gap-x:10px }
  .diary .entry { padding:17px 0; grid-template-columns:var(--time) var(--medal) minmax(0,1fr) 14px }
  .diary .arrow { width:14px }
  .diary .note { font-size:.96em }
  .diary time { font-size:1em }
  .diary strong { font-size:1.07em }
  .diary .badge svg { width:20px }
  .large-cards { margin-top:10px }
  .large-cards strong,.large-cards time { font-size:1.03em }
}
@container(max-width:329px) {
  .diary { --medal:32px; --time:43px; --gap-x:8px }
  .diary .entry { grid-template-columns:var(--time) var(--medal) minmax(0,1fr); grid-template-areas:"time icon title" "time icon note" }
  .diary .arrow { display:none }
  .diary time { font-size:.92em }
  .large-cards .entry { column-gap:9px }
  .large-cards time { padding-right:9px }
}
@media(hover:hover) {
  .entry:hover { filter:none }
  .entry:hover strong,.entry:hover .arrow { color:var(--g) }
  .large-cards .entry:hover { background:#f5faf7 }
}
@media(prefers-reduced-motion:no-preference) {
  li { animation:show-entry .32s cubic-bezier(.16,.75,.3,1) calc(var(--order) * 34ms) backwards }
  @keyframes show-entry { from { opacity:.45; transform:translateY(7px) } }
  .entry { transition:border-color .22s,box-shadow .22s }
  .arrow,.badge { transition:transform .22s ease }
  @media(hover:hover) {
    .entry:hover .badge { transform:translateY(-2px) rotate(-4deg) }
    .entry:hover .arrow { transform:translateX(2px) }
  }
  .entry:active .badge { transform:scale(.94) }
}
</style>
