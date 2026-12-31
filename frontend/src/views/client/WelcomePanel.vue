<script setup lang="ts">
import { Phone, ShieldCheck, Type } from 'lucide-vue-next'
import { extra, toggleSize } from '../../elderText'
import { dayLabel, weekday } from './dates'

defineProps<{ name:string; elder:boolean; today:string; count:number; latest?:string; profileOnly?:boolean }>()
defineEmits<{ contact:[]; share:[]; permissions:[] }>()
</script>

<template>
  <section class="welcome" :class="{ personal: elder }">
    <div class="masthead">
      <time :datetime="today">{{ dayLabel(today) }}<i aria-hidden="true"></i>星期{{ weekday(today) }}</time>
      <button v-if="elder" class="size" :aria-pressed="extra" aria-label="切换特大字" @click="toggleSize">
        <Type :size="20" aria-hidden="true"/>{{ extra ? '切回大字' : '特大字' }}
      </button>
    </div>
    <div class="greeting">
      <h1>
        <span class="name">{{ name }}<svg aria-hidden="true" viewBox="0 0 160 14" preserveAspectRatio="none">
          <path fill="#edb958" d="M0 10C30 3 104 -5 151 4L159 7L142 7L154 10Q77 6 7 14L11 12Z"/>
        </svg></span>{{ elder ? '，您好' : profileOnly ? '的入住信息' : '的照护日常' }}
      </h1>
      <p v-if="profileOnly" class="report">本次入住仅共享基本资料</p>
      <p v-else-if="count" class="report">
        <span>今天有 <b>{{ count }}</b> 条照护记录</span>
        <span v-if="latest" class="latest">最近一次 <b>{{ latest }}</b></span>
      </p>
      <p v-else class="report">今天暂无可查看的照护记录</p>
    </div>
    <div class="actions">
      <button class="btn" @click="$emit('contact')">
        <Phone :size="19" aria-hidden="true"/>{{ elder ? '联系前台' : '联系中心' }}
      </button>
      <button v-if="elder" class="btn outline" @click="$emit('share')">
        <ShieldCheck :size="20" aria-hidden="true"/>家属授权
      </button>
      <button v-else-if="!profileOnly" class="btn outline" @click="$emit('permissions')">
        <ShieldCheck :size="19" aria-hidden="true"/>查看共享范围
      </button>
    </div>
  </section>
</template>

<style scoped>
.welcome {
  --wash:247 247 231;
  position:relative; isolation:isolate; overflow:hidden; border-radius:var(--client-radius);
  display:grid; align-content:center; gap:14px; grid-template-columns:minmax(0,1fr);
  padding:clamp(20px,2.45cqi,30px) 4.2%; min-height:clamp(242px,23.5cqi,292px);
  color:var(--strong); background:rgb(var(--wash)); box-shadow:var(--shadow-sm);
}
.welcome::before,.welcome::after { content:""; position:absolute; inset:0; pointer-events:none }
.welcome::before {
  z-index:-1;
  background:linear-gradient(90deg,rgb(var(--wash) / .91),rgb(var(--wash) / .68) 32%,transparent 60%),
             url('/garden.webp') center 35% / cover;
}
.welcome::after { border-radius:inherit; box-shadow:inset 0 0 0 1px #63400912 }
.personal {
  --wash:255 244 224;
  padding-block:clamp(14px,1.72cqi,22px) clamp(23px,2.55cqi,32px);
}
.personal::before {
  background-image:linear-gradient(90deg,rgb(var(--wash) / .86),rgb(var(--wash) / .59) 34%,transparent 64%),
                   url('../../assets/tea.webp');
  background-position:center,center 64%;
}
.masthead { display:flex; align-items:center; justify-content:space-between; gap:5px 12px; flex-wrap:wrap }
time {
  display:flex; align-items:center; gap:.62em; color:#465d4b; font-size:1em;
  font-weight:600; letter-spacing:.04em; white-space:nowrap;
}
time i { width:5px; height:5px; border-radius:50%; background:var(--accent) }
.size {
  display:inline-flex; align-items:center; gap:7px; border-radius:99px;
  background:#fffefaef; box-shadow:0 2px 9px #6e57311a; min-height:46px;
  border:1px solid #dacfb9; color:var(--strong); font-size:max(18px,.86em); font-weight:650; padding:6px 16px;
}
.size[aria-pressed=true] { background:var(--strong); color:white; border-color:var(--strong) }
.greeting { width:60% }
h1 {
  font:800 clamp(30px,3.65cqi,47px)/1.32 var(--serif); color:#103f32; letter-spacing:.035em;
  text-wrap:balance;
}
.personal h1 { font-size:clamp(1.5em,4.05cqi,2.35em) }
.name { display:inline-block; max-width:100%; position:relative; isolation:isolate; overflow-wrap:anywhere }
.name svg { position:absolute; width:100%; bottom:-.045em; left:0; height:.25em; opacity:.73; z-index:-1 }
.report {
  display:flex; align-items:baseline; flex-wrap:wrap; gap:1px .3em; margin-top:10px;
  font-size:1.1em; line-height:1.6; color:#335341; text-wrap:pretty;
}
.personal .report { font-size:1em }
.report b { color:var(--strong); font-weight:700 }
.latest { border-left:1px solid #62745566; padding-left:.84em; margin-left:.55em; white-space:nowrap; line-height:1.1 }
.actions { display:flex; flex-wrap:wrap; gap:12px; margin-top:7px }
.actions .btn { border-radius:99px; padding-inline:1.13em }
.actions .btn.outline { color:var(--strong); border-color:#496d5357; background:#fffef6de }
@container(max-width:900px) {
  .greeting { width:56% }
  .welcome { gap:12px; min-height:211px }
  .personal .latest { margin:0; padding:0; border:0; flex-basis:100%; line-height:1.5 }
}
@container(max-width:680px) {
  .welcome { gap:10px; min-height:200px }
  .welcome::before {
    background-image:linear-gradient(90deg,rgb(var(--wash) / .99),rgb(var(--wash) / .92) 32%,transparent 68%),
                     url('/garden.webp');
    background-position:center,64% 40%;
  }
  .personal::before {
    background-image:linear-gradient(90deg,rgb(var(--wash) / .96),rgb(var(--wash) / .77) 41%,transparent 75%),
                     url('../../assets/tea.webp');
    background-position:center,66% 60%;
  }
  h1 { font-size:clamp(23px,5.45cqi,29px); letter-spacing:.015em }
  .personal h1 { font-size:clamp(1.16em,6.55cqi,1.5em) }
  .greeting { width:60% }
  .report { margin-top:7px; font-size:1em }
  .latest { margin:0; padding:0; border:0; flex-basis:100%; line-height:1.5 }
  .actions { gap:9px }
  .actions .btn { padding-inline:.79em }
  .size { padding-inline:12px }
}
@container(max-width:460px) {
  .welcome { padding:17px 4.5% 18px }
  .personal { padding-top:10px }
  .welcome::before {
    background-image:linear-gradient(90deg,rgb(var(--wash) / .99),rgb(var(--wash) / .92) 32%,transparent 66%),
                     url('/garden.webp');
    background-size:cover,auto max(190px,100%);
    background-position:center,64% 50%;
  }
  .personal::before {
    background-image:linear-gradient(90deg,rgb(var(--wash) / .99),rgb(var(--wash) / .84) 46%,transparent 84%),
                     url('../../assets/tea.webp');
    background-position:center,74% 50%;
  }
  .personal .greeting { width:71% }
  .personal .report { font-size:.95em }
  .masthead { gap:4px }
  .size { font-size:18px; padding-inline:11px; gap:5px }
  time { font-size:15px }
  .personal time { font-size:max(17px,.8em); gap:6px; letter-spacing:0 }
  .actions { gap:8px; margin-top:4px }
  .actions .btn { padding-inline:12px }
}
@container(max-width:365px) {
  .greeting { width:59% }
  .personal .greeting { width:74% }
  .personal time { font-size:17px }
  .actions .btn { padding-inline:11px }
  .actions svg { display:none }
  .size { padding-inline:9px }
  .size svg { display:none }
}
@media(orientation:landscape) and (max-height:535px) {
  .welcome { min-height:166px; gap:7px; padding-block:12px 16px }
  .actions { margin-top:3px }
  .report { margin-top:5px }
}
@media(hover:hover) {
  .actions .btn.outline:hover,.size:not([aria-pressed=true]):hover { background:var(--paper); border-color:var(--g) }
}
@media(prefers-reduced-motion:no-preference) {
  .name svg { transform-origin:left center; animation:brush .62s var(--ease) .06s backwards }
  @keyframes brush { from { transform:scaleX(.08); opacity:0 } }
}
</style>
