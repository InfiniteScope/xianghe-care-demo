<script setup lang="ts">
import { ArrowUpRight } from 'lucide-vue-next'
import type { Component } from 'vue'

defineProps<{
  items: { action: string; title: string; count: string | number; unit: string; icon?: Component; highlight?: boolean }[]
  percent: number
}>()
defineEmits<{ select: [action: string] }>()
</script>

<template>
  <div class="metrics">
    <div class="stats">
      <button v-for="(item, index) in items" :key="item.action" :data-action="item.action"
        class="stat" :class="{ primary: !index, attention: item.highlight }" @click="$emit('select', item.action)">
        <span class="metric">
          <component v-if="item.icon" :is="item.icon" :size="18" aria-hidden="true"/>
          {{ item.title }}<ArrowUpRight class="arrow" :size="16" aria-hidden="true"/>
        </span>
        <span class="value"><strong>{{ item.count }}</strong><small>{{ item.unit }}</small></span>
        <svg v-if="!index" class="meter" viewBox="0 0 72 72" aria-hidden="true">
          <circle cx="36" cy="36" r="31" fill="none" stroke="#ffffff30" stroke-width="5"/>
          <circle v-if="percent > 0" class="ring" cx="36" cy="36" r="31" fill="none" stroke="#f0cd94"
            stroke-linecap="round" stroke-width="5" pathLength="100" :stroke-dasharray="percent + ' 100'" transform="rotate(-90 36 36)"/>
          <path d="M29 42c-4-10 7-14 17-17-2 11-4 19-13 19M27 47l12-14" stroke="#fef2d8" stroke-linecap="round" stroke-width="2" fill="none"/>
        </svg>
      </button>
    </div>
  </div>
</template>

<style scoped>
.metrics{container-type:inline-size;min-width:0}
.stats{display:grid;grid-template-columns:1.35fr repeat(3,minmax(0,1fr));background:var(--paper);border-radius:var(--rad);border:1px solid var(--line);box-shadow:var(--shadow-sm);overflow:hidden}
.stat{position:relative;display:grid;align-content:center;gap:12px;text-align:left;padding:22px clamp(16px,2.6cqw,34px);overflow-wrap:anywhere}
.stat:focus-visible{z-index:1;outline-offset:-4px}
.stat:not(.primary):hover{background:var(--soft)}
.stat:nth-child(n+3):before{content:'';position:absolute;left:0;top:20%;height:60%;border-left:1px solid var(--line)}
.metric,.value{display:flex;align-items:center;gap:8px}
.metric{color:var(--sub);font-size:15px;font-weight:550}
.metric svg{color:var(--g)}
.metric .arrow{color:var(--sub);margin-left:auto}
.value{align-items:baseline;flex-wrap:wrap;row-gap:0}
strong{font-size:clamp(30px,3.7cqw,41px);font-weight:630;letter-spacing:-.035em;line-height:1.12}
small{font-size:14px;color:var(--sub)}
.primary{color:white;background:radial-gradient(ellipse at 95% 125%,#397764,transparent 68%),linear-gradient(110deg,#103e37,#145548);margin:-1px 0 -1px -1px}
.primary .metric,.primary small{color:#e6f1e9}
.primary .arrow{display:none}
.primary:hover{background-color:var(--strong);box-shadow:inset 0 0 0 80px #ffffff08}
.meter{position:absolute;right:9%;width:min(26%,76px);top:50%;transform:translateY(-50%)}
.attention strong,.attention .metric svg:first-child{color:var(--accent)}
@media(prefers-reduced-motion:no-preference){
  .arrow{transition:transform .2s var(--ease)}
  button:hover .arrow{transform:translate(2px,-2px)}
  .ring{animation:fill-meter .65s var(--ease);transition:stroke-dasharray .35s}
  @keyframes fill-meter{from{stroke-dasharray:0 100}}
}
@container(max-width:820px){
  .stat{padding:17px 16px;gap:8px}
  .metric{font-size:14px;gap:5px}
  .arrow{display:none}
  .meter{right:6%;width:24%}
}
@container(max-width:650px){
  .stats{grid-template-columns:repeat(2,minmax(0,1fr))}
  .stat:nth-child(n+3){border-top:1px solid var(--line)}
  .stat:nth-child(3):before{display:none}
  .metric{font-size:14px}
  .metric .arrow{display:block}
  .primary .arrow{display:none}
  .stat{padding:14px 16px;gap:6px}
  strong{font-size:26px}
}
@container(max-width:385px){
  .metric .arrow{display:none}
  .meter{width:20%;right:5%}
  .stat{padding:13px 11px}
  .value{column-gap:4px}
  strong{font-size:24px}
  small{font-size:13px}
}
@container(max-width:330px){.meter,.metric svg{display:none}}
@media(max-height:520px) and (orientation:landscape){.stat{padding-block:11px;gap:3px}.meter{max-width:48px}strong{font-size:24px}}
</style>
