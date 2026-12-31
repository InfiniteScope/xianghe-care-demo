<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { Search, ChevronRight } from 'lucide-vue-next'
import type { Care, Stay } from '../../types'
import { matchesPerson, numberOf, stamp, stayCode } from './common'
import { categoryOf } from './categories'

const props = defineProps<{
  records: Care[]; stays: Stay[]; today: string
  pendingOnly: boolean; admin: boolean; supervisor: boolean; intent?: string
}>()
defineEmits<{ read: [record: Care] }>()
const query = ref('')
const day = ref('')
const limit = ref(20)
const scope = ref<'all' | 'out' | 'review'>('all')
const visits = computed(() => new Map(props.stays.map(stay => [stay.id, stay])))
const reviewCount = computed(() => props.records.filter(c => c.pending && c.canReview).length)
watch([day, query, scope], () => { limit.value = 20 })
const filtered = computed(() => props.records.filter(c => {
  if (scope.value === 'review' && !(c.pending && c.canReview)) return false
  if (day.value && !c.happenedAt.startsWith(day.value)) return false
  const visit = visits.value.get(c.stayId)
  if (scope.value === 'out' && !visit?.dischargedAt) return false
  return matchesPerson(visit ?? c, query.value) || c.kind.includes(query.value.trim())
}))
const rows = computed(() => filtered.value.slice(0, limit.value).map(c => ({
  c, category: categoryOf(c.kind), visit: visits.value.get(c.stayId),
})))
function reset(next: 'all' | 'review') {
  scope.value = next
  query.value = ''
  day.value = ''
}
// 概览传入的是该次统计的自然日，跨午夜点击也不改用浏览器日期。
watch(() => props.intent, intent => {
  reset(intent === 'review' && props.supervisor ? 'review' : 'all')
  if (intent && /^day:\d{4}-\d{2}-\d{2}$/.test(intent)) day.value = intent.slice(4)
}, { immediate: true })
</script>

<template>
  <section class="card record-list">
    <h2 v-if="pendingOnly">待我核对的护理记录</h2>
    <div v-if="admin" class="scope" role="group" aria-label="复核状态">
      <button :aria-pressed="scope === 'all'" @click="scope = 'all'">全部记录</button>
      <button :aria-pressed="scope === 'out'" @click="scope = 'out'">已退住</button>
      <button v-if="supervisor" :aria-pressed="scope === 'review'" @click="reset('review')">待院方复核 · {{ reviewCount }}</button>
    </div>
    <div class="staff-tools">
      <label class="staff-search">
        <Search :size="18"/>
        <input type="search" aria-label="搜索护理记录" v-model="query" placeholder="姓名、档案号、入住单号或护理项目">
      </label>
      <div class="row">
        <input type="date" v-model="day" :max="today" aria-label="按护理日期筛选">
        <button class="link" @click="reset('all')">清除筛选</button>
      </div>
    </div>
    <p class="secondary count" aria-live="polite">
      <span v-if="day">{{ day }} · </span>共 {{ filtered.length }} 条{{ pendingOnly ? '待核对记录' : '记录' }}
      <span v-if="scope === 'review'"> · 包含退住后的待复核记录</span>
      <span v-else> · 按实际护理时间排序</span>
    </p>
    <button v-for="{ c, category, visit } in rows" :key="c.id" class="entry note" @click="$emit('read', c)">
      <span class="dot" :style="{ background: category.bg, color: category.color }"><component :is="category.icon" :size="21"/></span>
      <span class="copy">
        <strong>{{ c.name }} · {{ c.kind }}</strong>
        <span v-if="c.pending" class="chip amber">{{ c.canReview || (!admin && visit?.nurseId !== c.authorId) ? '待院方复核' : '待核对' }}</span>
        <span class="secondary summary">{{ c.summary }}</span>
      </span>
      <span class="facts">
        <b>入住单 {{ stayCode(c.stayId) }}</b>
        <span class="secondary">{{ numberOf(c.personId) }} · {{ c.bed }} 床</span>
      </span>
      <span class="secondary author">{{ c.author }}</span>
      <span class="when">
        <time>{{ stamp(c.happenedAt) }}</time>
        <span v-if="visit?.dischargedAt" class="secondary departure">已退住</span>
      </span>
      <ChevronRight class="chevron" :size="17"/>
    </button>
    <div class="empty" v-if="!filtered.length">{{ (pendingOnly || scope === 'review') && !day && !query ? '目前没有待处理的核对申请' : '没有符合条件的护理记录' }}</div>
    <button v-if="limit < filtered.length" class="btn outline more" @click="limit += 20">查看更多</button>
  </section>
</template>

<style scoped>
h2{margin-bottom:16px}
.record-list{container-type:inline-size}
.scope{display:flex;flex-wrap:wrap;gap:6px;margin-bottom:16px}
.scope button{padding:9px 12px;border-radius:12px;font-size:15px;color:var(--sub);min-height:42px}
.scope button[aria-pressed=true]{background:var(--soft);color:var(--strong);font-weight:600}
.row{max-width:100%;min-width:0}
.row input{min-width:0;max-width:184px}
.link{white-space:nowrap}
.count{margin-bottom:12px}
.note{display:grid;align-items:center;column-gap:14px;grid-template-columns:auto minmax(0,1fr) 150px 78px 150px auto}
.copy{min-width:0}
.summary{display:block;text-overflow:ellipsis;overflow:hidden;white-space:nowrap;margin-top:3px}
.chip{margin-left:6px}
.facts,.when{display:grid;gap:2px;font-size:14px}
.facts b{font-weight:550}
.when{text-align:right}
.departure{justify-self:end}
.chevron{color:var(--sub)}
@container(max-width:750px){
  .note{grid-template-columns:auto minmax(0,1fr) 140px 144px auto;column-gap:8px}
  .author{display:none}
}
@container(max-width:600px){
  .note{grid-template-columns:minmax(0,1fr) auto;gap:8px}
  .note .dot,.chevron{display:none}
  .copy{grid-area:1/1/2/-1}
  .facts{grid-column:1}
  time,.facts,.when{font-size:13px}
  .row{width:100%;justify-content:space-between}
  .scope{gap:2px}
  .scope button{padding:8px;font-size:14px}
}
@container(max-width:285px){
  .note{grid-template-columns:minmax(0,1fr)}
  .when{display:flex;gap:8px;flex-wrap:wrap}
}
@media(prefers-reduced-motion:no-preference){
  .scope button,.dot{transition:background-color .18s,color .18s,transform .18s}
  .note:hover .dot{transform:translateY(-2px)}
}
</style>
