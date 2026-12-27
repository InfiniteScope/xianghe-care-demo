<script setup lang="ts">
import { ref } from 'vue'
import { ArrowRight, Eye, EyeOff, KeyRound, UserRound, ShieldCheck, LoaderCircle } from 'lucide-vue-next'
import type { Me } from '../types'
import { api } from '../api'
const emit = defineEmits<{ login:[user:Me] }>()
const username = ref('')
const password = ref('')
const pending = ref(false)
const error = ref('')
const show = ref(false)
async function submit() {
  if (pending.value) return
  pending.value = true
  error.value = ''
  try {
    emit('login',await api<Me>('/login',{username:username.value,password:password.value}))
  } catch(e) {
    error.value = (e as Error).message
    password.value = ''
  } finally {
    pending.value = false
  }
}
</script>
<template>
  <main class="entry">
    <div class="brand row"><img width="43" height="43" src="/leaf.svg" alt=""/>祥和颐养中心</div>
    <form @submit.prevent="submit">
      <h1>欢迎回家<span aria-hidden="true">。</span></h1>
      <p class="muted">长者、家属与工作人员请使用各自的账号</p>
      <label class="field">账号
        <span class="control"><UserRound :size="21"/><input name="username" v-model.trim="username" autocomplete="username" autocapitalize="none" placeholder="请输入账号" maxlength="40" required /></span>
      </label>
      <label class="field" for="password">密码
        <span class="control"><KeyRound :size="21"/>
          <input id="password" name="password" v-model="password" :type="show?'text':'password'" placeholder="请输入密码" autocomplete="current-password" required maxlength="64"/>
          <button class="show" type="button" :aria-label="show?'隐藏密码':'显示密码'" @click="show=!show"><EyeOff v-if="show" :size="22"/><Eye v-else :size="22"/></button>
        </span>
      </label>
      <p class="error" role="alert" v-if="error">{{ error }}</p>
      <button class="btn enter" :disabled="pending">{{ pending?'正在登录…':'登录' }}<LoaderCircle v-if="pending" class="spin" :size="21"/><ArrowRight v-else :size="20"/></button>
    </form>
    <div class="caption row"><ShieldCheck :size="17"/>实训演示环境，请仅使用模拟资料</div>
  </main>
</template>
<style scoped>
.entry{
  min-height:100dvh;display:grid;align-items:center;grid-template-rows:auto 1fr auto;
  grid-template-columns:minmax(0,1fr);position:relative;isolation:isolate;gap:32px;
  padding:clamp(26px,6vh,72px) clamp(32px,8.2vw,180px);
  background:#faf9f0;overflow:hidden;
}
.entry::before{
  content:"";position:absolute;inset:0;z-index:-1;
  background:linear-gradient(90deg,#f9f8ee 6%,#f9f8eef5 24%,#f9f8eea1 35%,transparent 53%),url('/garden.webp') 90% center/cover;
}
.brand{font:800 24px/1.5 var(--serif);color:var(--strong);letter-spacing:2px}
form{width:min(382px,100%);display:grid;gap:22px;animation:appear .44s var(--ease)}
h1{font:800 clamp(40px,3.5vw,56px)/1.3 var(--serif);letter-spacing:.08em;color:#133e33}
h1 span{color:#b87534}
.muted{margin:-12px 0 10px;font-size:16px;color:#4f6459}
.field{font-weight:600;font-size:17px;gap:8px}
.control{display:flex;align-items:center;position:relative;color:#59796b}
.control>svg{position:absolute;left:16px;pointer-events:none}
.control input:not([type=radio]):not([type=checkbox]){
  color:var(--ink);font-weight:400;padding:13px 46px;min-height:55px;
  border-color:#cdd9cf;border-radius:13px;box-shadow:0 2px 6px #253d3010;background:#fffefaed
}
.control input:not([type=radio]):not([type=checkbox]):focus{border-color:#23836a;box-shadow:0 0 0 4px #21876720;background:white}
.control:focus-within{color:var(--strong)}
.show{position:absolute;right:3px;width:48px;height:48px;display:grid;place-items:center}
.enter{position:relative;min-height:56px;font-size:19px;letter-spacing:.12em;margin-top:7px;border-radius:14px;box-shadow:0 8px 22px -7px #12634e59}
.enter svg{position:absolute;right:20px;transition:transform .25s var(--ease)}
.enter:not(:disabled):hover svg{transform:translateX(4px)}
.spin{animation:spin .8s linear infinite}
@keyframes spin{to{transform:rotate(360deg)}}
.caption{font-size:14px;color:#486156;gap:6px}
@media(min-width:751px) and (max-aspect-ratio:17/10){
  .entry::before{background-position:0 0,77% center;background-size:cover,auto 100%}
  .entry{padding-inline:7vw}
  form{width:min(36vw,380px)}
}
@media(min-width:751px) and (max-aspect-ratio:14/10){
  .entry{padding-inline:5vw}
  .entry::before{background:linear-gradient(90deg,#f9f8ee 12%,#f9f8eef2 34%,#f9f8ee44 58%,transparent 75%),url('/garden.webp') 67% center/auto 100%}
  form{width:min(40vw,380px)}
}
@media(max-width:750px),(max-aspect-ratio:4/5){
  .entry{padding:22px clamp(22px,7vw,75px) max(24px,env(safe-area-inset-bottom));gap:20px;justify-items:center}
  .entry::before{height:clamp(170px,35vh,390px);background:linear-gradient(0deg,#faf9f0 0%,transparent 28%),url('/garden.webp') 90% 34%/cover}
  .brand{background:#fffef8ed;border-radius:28px;padding:2px 14px 2px 6px;justify-self:start;margin-bottom:clamp(94px,21vh,250px);font-size:18px;gap:4px}
  .brand img{width:32px;height:34px}
  .entry form{gap:17px;width:min(390px,100%)}h1{font-size:34px}
  .muted{font-size:15px;margin:-8px 0 5px}.caption{font-size:13px}
}
@media(max-height:550px) and (orientation:landscape){
  .entry{gap:10px;padding:12px 5vw;justify-items:start}
  .brand{margin-bottom:0;font-size:19px;padding:0;background:none}.brand img{width:33px;height:32px}
  .entry form{gap:10px;width:min(340px,49vw)}.entry::before{height:100%;background:linear-gradient(90deg,#faf9f0 10%,#faf9f0d6 40%,transparent 68%),url('/garden.webp') 88% center/cover}
  .muted,.caption,h1{display:none}.enter{min-height:45px}.field{font-size:15px;gap:3px}
  .control input:not([type=radio]):not([type=checkbox]){min-height:44px;padding-block:9px;font-size:16px}
}
</style>
