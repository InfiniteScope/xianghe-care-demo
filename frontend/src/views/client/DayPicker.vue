<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { CalendarDays, ChevronLeft, ChevronRight } from 'lucide-vue-next'
import { addDays, dayLabel, weekday } from './dates'

const props = defineProps<{ day: string; today: string; start: string; counts: Map<string, number> }>()
const emit = defineEmits<{ select: [value: string] }>()
const end = ref(props.today)
const week = computed(() => Array.from({ length: 7 }, (_, i) => addDays(end.value, i - 6)))
watch(() => props.day, day => {
  if (!week.value.includes(day)) end.value = day
})

function shift(offset: number) {
  const day = addDays(props.day, offset)
  const nextEnd = addDays(end.value, offset)
  end.value = nextEnd > props.today ? props.today : nextEnd
  emit('select', day < props.start ? props.start : day > props.today ? props.today : day)
}

function readDate(event: Event) {
  const field = event.target as HTMLInputElement
  if (field.value && field.validity.valid) emit('select', field.value)
  else field.value = props.day
}
</script>

<template>
  <div class="card picker">
    <div class="controls">
      <label>
        <CalendarDays :size="22" aria-hidden="true"/>
        <input type="date" aria-label="选择记录日期" :value="day" :min="start" :max="today" @change="readDate"/>
      </label>
      <div class="paging">
        <button aria-label="前七天" :disabled="week[0] <= start" @click="shift(-7)"><ChevronLeft/></button>
        <button aria-label="后七天" :disabled="end >= today" @click="shift(7)"><ChevronRight/></button>
      </div>
    </div>
    <div class="week">
      <button v-for="d in week" :key="d" :aria-pressed="d === day" :disabled="d < start"
              :aria-label="dayLabel(d) + '，' + (d < start ? '尚未入住' : (counts.get(d) || 0) + ' 条记录')"
              @click="emit('select', d)">
        <span>周{{ weekday(d) }}</span>
        <b>{{ d === today ? '今' : Number(d.slice(-2)) }}</b>
        <small v-if="d >= start && counts.get(d)">{{ counts.get(d) }} 条</small>
        <small v-else aria-hidden="true">—</small>
      </button>
    </div>
  </div>
</template>

<style scoped>
.picker { padding:var(--pad) }
.controls,.paging,label,.paging button { display:flex; align-items:center; gap:8px; color:var(--g) }
.controls { justify-content:space-between; margin-bottom:17px; flex-wrap:wrap }
label { min-width:0; font-weight:600 }
.picker label input { padding:7px 8px; width:auto; max-width:100%; min-height:46px; color:#173f31; font:inherit; border:1px solid var(--line); border-radius:10px }
.paging button { justify-content:center; border-radius:50%; border:1px solid var(--line); width:46px; height:46px }
.week { display:grid; grid-template-columns:repeat(7,minmax(0,1fr)); gap:clamp(7px,1.1cqi,17px) }
.week button {
  border-radius:15px; display:grid; justify-items:center; gap:6px; padding:12px 0;
  color:#304f40; background:#f6f8f4; border:1px solid transparent;
}
.week span,.week small { font-size:max(.84em,14px) }
.week b { font-size:1.29em; font-weight:660; line-height:1.3 }
.week small { color:#566b5b }
button:disabled { opacity:.48 }
.week button[aria-pressed=true] { background:var(--g); color:white; box-shadow:0 4px 12px #1d64411a }
.week button[aria-pressed=true] small { color:white }
@media(hover:hover) {
  button:enabled:not([aria-pressed=true]):hover { border-color:#8ab99e; background:var(--soft); filter:none }
}
@container(max-width:550px) {
  .picker { padding:13px 10px 11px }
  .week { gap:3px }
  .week button { border-radius:11px; padding:10px 0; gap:5px }
  .week span,.week small { font-size:clamp(14px,.83em,16px) }
  .week b { font-size:1.1em }
  label svg { display:none }
  .paging { margin-left:auto; gap:5px }
  .controls { gap:5px; margin:0 2px 13px }
  .picker label input { padding-inline:7px }
}
@container(max-width:349px) {
  .week { grid-template-columns:repeat(4,minmax(0,1fr)); gap:5px }
  .week button { gap:0; padding-block:5px }
}
@media(orientation:landscape) and (max-height:535px) {
  .picker { padding:10px 14px 12px }
  .controls { margin-bottom:8px }
  .week button { padding-block:8px; gap:0 }
  .week small { display:none }
}
@media(prefers-reduced-motion:no-preference) {
  button { transition:border-color .18s,background-color .18s,color .18s }
  .week button[aria-pressed=true] b { animation:select-day .26s ease-out }
  @keyframes select-day { from { transform:translateY(2px); opacity:.65 } }
}
</style>
