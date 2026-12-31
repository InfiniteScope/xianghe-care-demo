<script setup lang="ts">
import { BedDouble, BookHeart, CalendarDays, ChevronRight, IdCard, UserRound } from 'lucide-vue-next'
import type { Profile as Stay } from '../../types'
import { stayDays } from './dates'
import GardenSprig from './GardenSprig.vue'

defineProps<{ stay: Stay; today: string; compact?: boolean; profileOnly?: boolean }>()
const emit = defineEmits<{ navigate: [page: 'calendar' | 'profile'] }>()
</script>

<template>
  <section class="card identity" :class="{ compact }">
    <div v-if="compact" class="split">
      <h2>家人信息</h2>
      <button class="link" @click="emit('navigate', 'profile')">查看档案<ChevronRight :size="16"/></button>
    </div>
    <div class="person">
      <GardenSprig class="sprig"/>
      <span class="face initial" :class="'tone'+(stay.personId%4)" aria-hidden="true">{{ stay.name.slice(0,1) }}</span>
      <div class="name">
        <h3>{{ stay.name }}</h3>
        <p>{{ stay.age }} 岁<span>·</span>入住第 {{ stayDays(stay.admittedAt,today) }} 天</p>
      </div>
    </div>
    <dl>
      <template v-if="!compact">
        <dt><IdCard/>长者编号</dt><dd>P{{ String(stay.personId).padStart(4,'0') }}</dd>
        <dt><CalendarDays/>入住日期</dt><dd>{{ stay.admittedAt.slice(0,10) }}</dd>
      </template>
      <dt><BedDouble/>房间床位</dt><dd>{{ stay.bed.replace('-', ' 室 · ') }} 床</dd>
      <dt><UserRound/>责任护理员</dt><dd>{{ stay.nurse }}</dd>
    </dl>
    <p v-if="compact" class="scope">共享范围限本次入住资料和照护摘要。长者撤回授权或退住后，共享即结束。</p>
    <button v-if="!compact && !profileOnly" class="btn outline" @click="emit('navigate', 'calendar')">
      <BookHeart :size="21"/>查看照护记录
    </button>
  </section>
</template>

<style scoped>
.identity { padding:var(--pad); overflow:hidden }
.compact { padding-top:15px }
.split { margin-bottom:9px; flex-wrap:wrap; gap:4px }
h2 { font-size:1.24em }
h3 { font-size:1.43em; font-weight:670; letter-spacing:.035em; color:#173f31 }
p { margin-top:5px; color:#425e50 }
p span { padding:0 .43em }
.person {
  position:relative; isolation:isolate; display:flex; align-items:center; gap:18px; overflow:hidden;
  margin:calc(-1 * var(--pad)) calc(-1 * var(--pad)) 0; padding:32px var(--pad);
  background:linear-gradient(111deg,#f1f7f0,#f5f4e2);
}
.name { min-width:0 }
.sprig { position:absolute; z-index:-1; right:-6px; bottom:-7px; width:min(33%,142px); opacity:.7 }
.compact .sprig { width:65px; right:-14px; opacity:.63 }
.compact .person { gap:13px; padding:13px; margin:0; border-radius:15px }
.compact h3 { font-size:1.24em }
.compact p { font-size:.94em }
.face {
  flex:none; width:82px; height:82px; border-radius:50%; box-shadow:0 0 0 3px #ffffffeb,0 3px 10px #6c805e25;
}
.compact .face { width:57px; height:57px }
.initial { display:grid; place-items:center; color:var(--g); background:var(--soft); font-size:1.5em;font-family:var(--serif);font-weight:700 }
.tone1{background:#f9e8d0;color:#83491b}.tone2{background:#dde9f4;color:#365a80}.tone3{background:#f8e1df;color:#953832}
dl { display:grid; gap:19px 8px; grid-template-columns:auto 1fr; margin:24px 0 0 }
.compact dl { gap:12px 8px; margin:17px 0 0; font-size:.96em }
.compact .scope { color:var(--sub); padding-top:15px; border-top:1px solid var(--line); margin-top:17px; line-height:1.75; font-size:.92em }
dt { display:flex; align-items:center; gap:9px; color:#51675a }
dt svg { color:#56846e; width:1.22em; height:1.22em; stroke-width:1.8 }
dd { text-align:right; margin:0; font-weight:600 }
.btn { margin-top:24px; width:100% }
@container(max-width:840px) {
  .person { gap:13px; padding-block:24px }
  .face { width:68px; height:68px }
  .sprig { width:74px; opacity:.47 }
  .compact .sprig { width:57px }
}
@container(max-width:365px) {
  .person { gap:11px }
  .sprig { opacity:.22 }
  dt { gap:5px }
  dt svg { display:none }
}
</style>
