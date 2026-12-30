<script setup lang="ts">
import { History } from 'lucide-vue-next'
import type { CarePeriod, CarePlan } from '../../types'
import { displayTime } from '../desk/people'

defineProps<{ periods:CarePeriod[]; plans:CarePlan[]; today:string }>()
const titles = { START:'开通', RENEW:'续费', SWITCH:'更换' }
</script>

<template>
  <section class="record">
    <h2 class="row"><History :size="22" aria-hidden="true"/>办理记录</h2>
    <p v-if="!periods.length" class="muted">本次入住还没有办理过套餐。</p>
    <article v-for="period in periods" :key="period.id" :data-period="period.id">
      <div class="split">
        <strong>{{ titles[period.action] }} · {{ period.name }}</strong>
        <span class="tag" :class="{past:period.endOn<today}">
          {{ period.endOn<today ? '已到期' : period.startOn>today ? '待生效' : '使用中' }}
        </span>
      </div>
      <p>{{ period.startOn }} 至 {{ period.endOn }}</p>
      <p class="stamp muted">{{ displayTime(period.createdAt) }} 办理
        <span v-if="period.priceFen!=null"> · 模拟支付 ¥{{ period.priceFen / 100 }}</span>
      </p>
      <details v-if="plans.some(p=>p.code===period.code)">
        <summary>服务内容</summary>
        <p>{{ plans.find(p=>p.code===period.code)?.services.join('、') }}</p>
      </details>
    </article>
  </section>
</template>

<style scoped>
.record{overflow-wrap:anywhere}
h2{font-size:1.15em;margin-bottom:12px}
article{padding-top:14px;border-top:1px solid var(--line)}
article+article{margin-top:12px}
.split{flex-wrap:wrap;gap:6px}
.tag,.stamp{font-size:.91em}
.past{color:var(--sub);background:#f0f3f2}
p{margin-top:6px}
summary{cursor:pointer;color:var(--g);font-weight:600;line-height:1.5;padding:10px 0}
summary:focus-visible{outline-offset:0}
details p{margin:0 0 6px}
</style>
