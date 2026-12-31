<script setup lang="ts">
import { ChevronRight, Footprints, HeartHandshake, Leaf, Soup } from 'lucide-vue-next'

const services = [
  { page:'profile', title:'我的喜好', hint:'饮食与生活习惯', icon:Leaf },
  { page:'meals', title:'每日菜单', hint:'看三餐、选餐或退餐', icon:Soup },
  { page:'care-plans', title:'护理套餐', hint:'选择或续费', icon:HeartHandshake },
  { page:'outings', title:'外出申请', hint:'申请与查看进度', icon:Footprints },
] as const
const emit = defineEmits<{ navigate: [page: typeof services[number]['page']] }>()
</script>

<template>
  <div role="group" class="card shortcuts" aria-label="常用操作">
    <button v-for="{ page, title, hint, icon } in services" :key="page"
            :aria-label="page === 'care-plans' ? '选择或续费护理套餐' : title"
            @click="emit('navigate', page)">
      <component :is="icon" :size="26" class="symbol" aria-hidden="true"/>
      <span><strong>{{ title }}</strong><small>{{ hint }}</small></span>
      <ChevronRight class="arrow" :size="19" aria-hidden="true"/>
    </button>
  </div>
</template>

<style scoped>
.shortcuts {
  display:grid; grid-template-columns:repeat(4,minmax(0,1fr)); padding:8px;
}
button {
  display:flex; position:relative; gap:clamp(10px,1.25cqi,16px); align-items:center;
  text-align:left; padding:14px clamp(10px,1.6cqi,22px); min-height:66px; border-radius:var(--radius-md);
}
button + button::before {
  content:""; position:absolute; inset:15% auto 15% 0; width:1px; background:var(--line);
}
strong { display:block; line-height:1.4; font-weight:650; letter-spacing:.015em }
small { display:block; margin-top:4px; line-height:1.5; font-size:.8em; color:var(--sub) }
.symbol { color:var(--g) }
.arrow { margin-left:auto; color:#638474 }
@container(max-width:1060px) {
  .arrow { display:none }
}
@container(max-width:900px) {
  button { justify-content:center; gap:10px; padding-inline:4px }
  small { display:none }
}
@container(max-width:620px) {
  .shortcuts { grid-template-columns:repeat(2,minmax(0,1fr)); padding:6px }
  button:nth-child(3)::before { display:none }
  button:nth-child(n+3)::after {
    content:""; position:absolute; inset:0 10% auto; height:1px; background:var(--line);
  }
}
@container(max-width:336px) {
  .shortcuts { padding:4px }
  button { gap:6px; padding-inline:1px }
  .symbol { width:22px }
}
@media(hover:hover) {
  button:hover { background:var(--soft) }
}
@media(prefers-reduced-motion:no-preference) {
  .arrow { transition:transform .2s var(--ease) }
  button:hover .arrow { transform:translateX(3px) }
  button:active { transform:scale(.98) }
}
</style>
