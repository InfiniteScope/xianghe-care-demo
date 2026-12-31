<script setup lang="ts">
import { defineAsyncComponent, nextTick, ref } from 'vue'
import { ArrowRight, Eye, EyeOff, KeyRound, UserRound, ShieldCheck, LoaderCircle } from 'lucide-vue-next'
import type { Me } from '../types'
import { api,toast } from '../api'
const PasswordDialog = defineAsyncComponent(()=>import('./PasswordDialog.vue'))
const action=ref<'register'|'reset'>()
const passwordInput=ref<HTMLInputElement>()
function start(mode:'register'|'reset'){
  if (pending.value) return
  show.value=false
  error.value=''
  password.value=''
  action.value=mode
}
function activated(name:string){
  username.value=name
  error.value=''
  password.value=''
  toast(action.value==='reset'?'密码已重置，请使用新密码登录':'注册完成，请使用新密码登录')
  action.value=undefined
  nextTick(()=>passwordInput.value?.focus())
}
const emit = defineEmits<{ login:[user:Me] }>()
const username = ref('')
const password = ref('')
const pending = ref(false)
const error = ref('')
const show = ref(false)
const capsLock = ref(false)
function checkCaps(event:KeyboardEvent) {
  capsLock.value=event.getModifierState('CapsLock')
}
async function submit() {
  if (pending.value) return
  pending.value = true
  error.value = ''
  try {
    emit('login',await api<Me>('/login',{username:username.value,password:password.value}))
  } catch(e) {
    error.value = (e as Error).message
    password.value = ''
    show.value = false
    nextTick(()=>passwordInput.value?.focus())
  } finally {
    pending.value = false
  }
}
</script>
<template>
  <main class="entry">
    <picture class="landscape" aria-hidden="true">
      <source media="(max-width:900px)" srcset="../assets/lakeside-small.webp"/>
      <img src="../assets/lakeside.webp" width="1496" height="842" alt="" fetchpriority="high"/>
    </picture>
    <form aria-label="祥和颐养中心登录" :aria-busy="pending" @submit.prevent="submit">
      <div class="brand row"><img width="36" height="36" src="/leaf.svg" alt=""/>祥和颐养中心</div>
      <div class="greeting">
        <h1 id="welcome">欢迎回家</h1>
        <p>长者、家属和工作人员请使用本人账号</p>
      </div>
      <div class="field">
        <div class="split"><label for="username">账号</label><button type="button" class="link activate" :disabled="pending" aria-haspopup="dialog" @click="start('register')">首次注册</button></div>
        <span class="control">
          <UserRound :size="21" aria-hidden="true"/>
          <input id="username" name="username" v-model.trim="username" autocomplete="username"
            autocapitalize="none" :spellcheck="false" placeholder="请输入账号" maxlength="40" required/>
        </span>
      </div>
      <div class="field">
        <div class="split"><label for="password">密码</label><span class="caps" role="status" v-if="capsLock">大写已开启</span><button type="button" class="link activate" :disabled="pending" aria-haspopup="dialog" @click="start('reset')">忘记密码</button></div>
        <span class="control">
          <KeyRound :size="21" aria-hidden="true"/>
          <input id="password" ref="passwordInput" name="password" v-model="password" :type="show?'text':'password'"
            @keydown="checkCaps" @keyup="checkCaps" @blur="capsLock=false"
            placeholder="请输入密码" autocomplete="current-password" required maxlength="64"/>
          <button class="show" type="button" :aria-label="show?'隐藏密码':'显示密码'" :aria-pressed="show" @click="show=!show">
            <EyeOff v-if="show" :size="21"/><Eye v-else :size="21"/>
          </button>
        </span>
      </div>
      <p class="error" role="alert" v-if="error">{{ error }}</p>
      <button type="submit" class="btn enter" :disabled="pending">
        {{ pending?'正在登录…':'登录' }}
        <LoaderCircle v-if="pending" class="spin" :size="21"/><ArrowRight v-else :size="20"/>
      </button>
      <div class="caption row"><ShieldCheck :size="16"/>实训演示环境，请仅使用模拟资料</div>
    </form>
  </main>
  <PasswordDialog v-if="action" :reset="action==='reset'" :username="username" @close="action=undefined" @done="activated"/>
</template>
<style scoped>
.caps{font-size:13px;color:var(--accent)}
form:focus-within{box-shadow:0 24px 84px -24px #153e3266,0 3px 16px #6145150d}
.brand img{border-radius:14px;padding:2px}
.caption{border-top:1px solid var(--line);padding-top:15px}
@media(max-height:710px){.caption{padding-top:4px;border:0}}

.activate{font-size:15px;min-height:40px;margin:-8px 0;padding-inline:6px}
.activate:hover{text-decoration:underline;text-underline-offset:.25em}
.entry{
  isolation:isolate;min-height:100vh;min-height:100dvh;position:relative;display:grid;
  grid-template-columns:minmax(0,1fr);place-items:center;padding:32px;
  background:linear-gradient(170deg,#e7eee3,#fcf4df 46%,#d8e2cf);
}
.landscape,.landscape::after{position:absolute;inset:0;pointer-events:none}
.landscape{z-index:-1}
.landscape img{display:block;width:100%;height:100%;object-fit:cover;object-position:50% 55%}
.landscape::after{content:"";background:linear-gradient(180deg,#f3dca212,transparent 55%,#163d3426)}
form{
  width:min(448px,100%);display:grid;grid-template-columns:minmax(0,1fr);gap:19px;
  border-radius:30px;padding:34px 44px 28px;
  border:1px solid #ffffffed;
  background:linear-gradient(147deg,#fffefafa 12%,#fffffffa 78%,#f9f9f0fa);
  box-shadow:0 22px 70px -20px #1d402d54,0 3px 12px #6145150d;
}
.brand,.caption{justify-content:center}
.brand{gap:7px;font:800 19px/1.5 var(--serif);color:#16523d;letter-spacing:.07em}
.greeting{text-align:center;margin:2px 0 6px}
h1{display:flex;align-items:center;justify-content:center;gap:15px;font:800 38px/1.35 var(--serif);letter-spacing:.075em;color:#103f32}
h1::before,h1::after{content:"";width:34px;height:1px;background:linear-gradient(90deg,transparent,#b68243)}
h1::after{transform:scaleX(-1)}
.greeting p{margin-top:8px;color:#53675e;font-size:15px;text-wrap:balance}
.field{gap:7px;font-weight:620;font-size:16px;color:#244a3c}
.control{display:flex;align-items:center;position:relative;color:#59796b}
.control>svg{position:absolute;left:16px;pointer-events:none}
.control input:not([type=radio]):not([type=checkbox]){
  color:var(--ink);font-weight:400;padding:12px 48px 12px 47px;min-height:53px;
  border-color:#cddad0;border-radius:13px;box-shadow:0 2px 3px #253d3005;background:#fff
}
.control input:not([type=radio]):not([type=checkbox]):focus{border-color:#23836a;box-shadow:0 0 0 4px #2187671a}
.control:focus-within{color:var(--strong)}
.show{position:absolute;right:3px;width:46px;height:46px;display:grid;place-items:center;border-radius:11px}
.show:hover{background:#eff5f0}
.enter{position:relative;min-height:54px;margin-top:6px;font-size:18px;letter-spacing:.2em;text-indent:.2em;
  border-radius:14px;background:linear-gradient(107deg,#167257,#105b49);box-shadow:0 7px 17px -6px #12634e59}
.enter svg{position:absolute;right:20px;transition:transform .24s var(--ease)}
.enter:not(:disabled):hover svg{transform:translateX(4px)}
.spin{animation:spin .8s linear infinite}
@keyframes spin{to{transform:rotate(360deg)}}
.caption{font-size:13px;color:#5c7065;gap:5px}
@media (min-width:761px) and (max-aspect-ratio:3/2){
  .landscape img{object-position:21% 50%}
  form{width:min(412px,48vw);padding-inline:32px}
}
@media(max-width:760px),(max-aspect-ratio:4/5){
  .entry{padding:clamp(112px,22dvh,240px) clamp(14px,5vw,32px) max(22px,env(safe-area-inset-bottom));align-content:center;background:#f3f3e9}
  .landscape{bottom:auto;height:clamp(225px,42dvh,510px)}
  .landscape img{object-position:10% 59%}
  .landscape::after{background:linear-gradient(180deg,transparent 66%,#f3f3e9 100%)}
  form{width:min(426px,100%);gap:16px;padding:25px clamp(19px,6vw,32px) 23px;border-radius:25px;
       box-shadow:0 16px 44px -19px #21432d42;background:#fffef9}
  .greeting{margin:0 0 4px}
  .brand{font-size:18px}.brand img{width:32px;height:32px}
  h1{font-size:32px;gap:10px}
  .greeting p{font-size:14px;margin-top:5px}
  .caption{font-size:12px}.enter{margin-top:3px}
}
@media (max-height:710px) and (orientation:portrait){
  .entry{padding-top:15dvh;padding-bottom:14px}
  .landscape{height:24dvh}
  .landscape img{object-position:10% 86%}
  .landscape::after{background:linear-gradient(180deg,transparent 74%,#f3f3e9 100%)}
  form{gap:11px;padding-block:18px}
  .field{gap:4px}.greeting p{font-size:13px}h1{font-size:28px}
}
@media (min-height:711px) and (max-height:800px) and (max-width:480px){
  .landscape{height:36dvh}
}
@media(max-height:620px) and (orientation:landscape){
  .entry{padding:12px 5vw}
  .landscape{height:100%}.landscape img{object-position:center}
  .landscape::after{background:none}
  .entry form{gap:10px;width:min(360px,64vw);padding:18px 28px;border-radius:21px}
  .brand{font-size:18px}.brand img{width:30px;height:30px}
  .greeting{display:none}
  .field{gap:3px;font-size:15px}.enter{min-height:45px;margin-top:3px}
  .control input:not([type=radio]):not([type=checkbox]){min-height:44px;padding-block:8px;font-size:16px}
}
@media(max-height:350px) and (orientation:landscape){
  .entry form{gap:6px;padding-block:12px}.caption{display:none}
}
</style>
