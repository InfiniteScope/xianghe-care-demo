<script setup lang="ts">
import { Phone, Sun } from 'lucide-vue-next'
import { dayLabel, weekday } from './dates'

defineProps<{ name:string; elder:boolean; today:string; count:number; latest?:string; profileOnly?:boolean }>()
defineEmits<{ contact:[] }>()
</script>

<template>
  <section class="welcome" :class="{ personal: elder }">
    <div class="greeting">
      <p v-if="!elder" class="today">
        <Sun aria-hidden="true" :size="19"/>{{ dayLabel(today) }}<i></i>星期{{ weekday(today) }}
      </p>
      <h1>
        <span class="name">{{ name }}<svg aria-hidden="true" viewBox="0 0 160 14" preserveAspectRatio="none">
          <path fill="#f1c772" d="M0 10C30 3 104 -5 151 4L159 7L142 7L154 10Q77 6 7 14L11 12Z"/>
        </svg></span>{{ elder ? '，您好' : profileOnly ? '的入住信息' : '的照护日常' }}
      </h1>
      <p v-if="profileOnly" class="report">本次入住仅共享基本资料</p>
      <p v-else-if="count && elder" class="report">今天有 <b>{{ count }}</b> 条记录</p>
      <p v-else-if="count" class="report">今日已记录 <b>{{ count }}</b> 次照护<span v-if="latest">，最近一次在 {{ latest }}</span></p>
      <p v-else class="report">今天暂无可查看的照护记录</p>
      <button class="btn" @click="$emit('contact')">
        <Phone :size="19" aria-hidden="true"/>{{ elder ? '联系前台' : '联系中心' }}
      </button>
    </div>
  </section>
</template>

<style scoped>
.welcome {
  position:relative; isolation:isolate; overflow:hidden; border-radius:var(--client-radius);
  display:flex; align-items:center; min-height:clamp(232px,23.6cqi,288px);
  color:#164a39; background:#eef0df; box-shadow:0 3px 20px #305f4106;
}
.welcome::before,.welcome::after { content:""; position:absolute; inset:0; pointer-events:none }
.welcome::before {
  z-index:-1;
  background-image:linear-gradient(90deg,#f7f6eac9 0%,#f7f7e963 37%,transparent 58%),url('/garden.webp');
  background-size:cover; background-position:center,center 36%;
}
.welcome::after { border-radius:inherit; box-shadow:inset 0 0 0 1px #4961300c }
.greeting { width:51%; margin:24px 0 24px 4.7% }
.today { display:flex; gap:8px; align-items:center; letter-spacing:.045em; font-size:15px; font-weight:550 }
.today i { width:3px; height:3px; border-radius:50%; background:#889779 }
.today svg { color:#bf740b }
h1 {
  margin:12px 0; line-height:1.35; font-size:clamp(26px,3.8cqi,46px); font-family:var(--client-serif);
  font-weight:800; color:#0e4535; letter-spacing:.035em; text-wrap:balance;
}
.name { display:inline-block; max-width:100%; position:relative; isolation:isolate; overflow-wrap:anywhere }
.name svg { position:absolute; width:100%; bottom:-.045em; left:0; height:.25em; opacity:.73; z-index:-1 }
.report { font-size:1.05em; color:#335745; letter-spacing:.015em }
.report b { color:var(--strong); font-size:1.08em }
.greeting .btn {
  background:#125e49; border-radius:99px; margin-top:22px; padding:10px 23px;
  box-shadow:0 5px 14px #164b3921,inset 0 1px #ffffff1c;
}
.personal { min-height:clamp(210px,22cqi,262px) }
.personal h1 { font-size:clamp(1.48em,4.1cqi,2.45em); margin-top:0 }
@container (max-width:850px) {
  .report span { display:none }
  .greeting { margin-block:21px }
  .welcome { min-height:205px }
  .welcome::before { background-position:center,58% 37% }
}
@container (max-width:580px) {
  .welcome::before {
    background-image:linear-gradient(90deg,#f6f6e9ed 0%,#f7f7e8c9 31%,#f7f7e840 52%,transparent 61%),url('/garden.webp');
    background-position:center,61% center;
  }
  .welcome { min-height:204px }
  .greeting { width:53%; margin-block:22px }
  .today { font-size:14px; gap:6px }
  .today svg { width:17px }
  h1 { margin:10px 0 9px; font-size:min(5.95cqi,27px); letter-spacing:.025em }
  .report { font-size:.96em }
  .greeting .btn { margin-top:17px; padding:9px 17px }
  .personal h1 { font-size:max(1.13em,6.8cqi) }
  .personal .report { font-size:.95em; text-wrap:balance }
}
@container (max-width:340px) {
  .greeting { width:54% }
  .personal .greeting { width:56% }
  .personal h1 { font-size:1.05em; letter-spacing:0 }
  .personal .report { font-size:.87em }
  .today { gap:4px }
  .greeting .btn { padding-inline:12px }
  .personal .greeting .btn { padding-inline:9px }
  .personal .greeting .btn svg { width:16px }
}
@media(orientation:landscape) and (max-height:535px) {
  .welcome { min-height:166px }
  .welcome::before { background-position:center,center 34% }
  .greeting { margin-block:14px }
  .greeting h1 { margin-block:4px }
  .greeting .btn { margin-top:10px }
}
@media(prefers-reduced-motion:no-preference) {
  .name svg { transform-origin:left center; animation:brush .62s cubic-bezier(.18,.75,.2,1) .06s backwards }
  @keyframes brush { from { transform:scaleX(.08); opacity:0 } }
  .today svg { animation:dawn .78s ease-out }
  @keyframes dawn { from { transform:rotate(-18deg); opacity:.55 } }
}

/* The teacup sits right of the greeting, even with extra-large text. */
.welcome.personal { background:#fff2d9 }
.personal .report { text-wrap:balance }
.welcome.personal::before {
  background-image:linear-gradient(90deg,#fff5e8cc 0%,#fff4df75 36%,transparent 61%),url('../../assets/tea.webp');
  background-position:center,center 59%;
}
@container(max-width:650px) {
  .welcome.personal::before {
    background-image:linear-gradient(90deg,#fff2dedb 10%,#fff2dea8 42%,transparent 71%),url('../../assets/tea.webp');
    background-position:center,60% 54%;
  }
}
@container(max-width:390px) {
  .welcome.personal::before {background-position:center,70% 55%}
}
</style>
