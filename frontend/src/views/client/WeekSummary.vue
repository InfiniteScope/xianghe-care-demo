<script setup lang="ts">
import { computed } from 'vue'
import { addDays, dayLabel } from './dates'

const props = defineProps<{ today: string; day: string; counts: Map<string, number> }>()
const emit = defineEmits<{ select: [day: string] }>()
const week = computed(() => Array.from({ length: 7 }, (_, i) => {
  const day = addDays(props.today, i - 6)
  return { day, count: props.counts.get(day) || 0 }
}))
const total = computed(() => week.value.reduce((n, d) => d.count + n, 0))
const max = computed(() => Math.max(1, ...week.value.map(d => d.count)))
</script>

<template>
  <section class="card trend">
    <div class="split">
      <h2>近七日照护</h2><span>共 <b>{{ total }}</b> 条</span>
    </div>
    <div class="plot">
      <button v-for="(d,i) in week" :key="d.day" :aria-pressed="day === d.day"
              :aria-label="dayLabel(d.day) + '，' + d.count + ' 条记录，查看当日照护'"
              :style="{ '--i': i }" @click="emit('select', d.day)">
        <strong>{{ d.count }}</strong>
        <span :style="{ height: Math.max(3, d.count / max * 59) + 'px' }"></span>
        {{ d.day === today ? '今天' : Number(d.day.slice(-2))+'日' }}
      </button>
    </div>
  </section>
</template>

<style scoped>
.trend { padding:var(--pad) }
h2 { font-size:1.24em }
.split span { color:var(--sub); font-size:.9em }
.split b { color:var(--g); font-size:1.1em }
.plot {
  display:grid; min-height:120px; grid-template-columns:repeat(7,minmax(0,1fr)); margin:17px -5px -6px;
  background:repeating-linear-gradient(0deg,transparent 0 33px,#eaf0eb 33px 34px);
}
.plot button {
  display:flex; align-items:center; justify-content:flex-end; gap:7px; flex-direction:column;
  padding:4px 0; color:#52665d; font-size:14px; border-radius:10px;
}
.plot button[aria-pressed=true] { color:var(--g); font-weight:650 }
.plot button strong { font-variant-numeric:tabular-nums; font-size:15px }
.plot button span { display:block; width:min(50%,25px); border-radius:6px 6px 0 0; background:#b7d8c9 }
.plot button[aria-pressed=true] span { background:linear-gradient(#279575,#11614d) }
@media(hover:hover) { .plot button:hover { background:#ecf5ebaf } }
@media(prefers-reduced-motion:no-preference) {
  .plot span {
    transform-origin:center bottom;
    animation:grow .4s cubic-bezier(.24,.83,.35,.99) calc(var(--i)*28ms) backwards;
    transition:height .2s;
  }
  @keyframes grow { from { transform:scaleY(.05) } }
  .plot button { transition:background-color .2s }
}
</style>
