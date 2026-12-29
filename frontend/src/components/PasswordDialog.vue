<script setup lang="ts">
import { ref } from 'vue'
import { KeyRound } from 'lucide-vue-next'
import { api } from '../api'
import Modal from './Modal.vue'
const props=defineProps<{change?:boolean; username:string}>()
const emit=defineEmits<{close:[];done:[username:string]}>()
const username=ref(props.username)
const code=ref('')
const original=ref('')
const password=ref('')
const confirmation=ref('')
const error=ref('')
const busy=ref(false)
async function submit(){
  if (busy.value) return
  error.value=''
  if (password.value!==confirmation.value) { error.value='两次输入的新密码不一致'; return }
  if ([...password.value].length<12 || new TextEncoder().encode(password.value).length>72) {
    error.value='密码至少 12 个字符，不能超过 72 字节'; return
  }
  busy.value=true
  try {
    if(props.change) await api('/password',{original:original.value,password:password.value})
    else await api('/activate',{username:username.value,code:code.value,password:password.value})
    emit('done',username.value)
  } catch(e) { error.value=(e as Error).message }
  finally {busy.value=false}
}
</script>
<template>
  <Modal :title="change?'修改密码':'激活账号或重置密码'" @close="!busy && emit('close')">
    <form class="stack" @submit.prevent="submit">
      <p class="muted">{{ change ? '修改后，所有设备都需要重新登录。' : '请使用前台或院方管理员当面交付的激活码。忘记密码时，请联系院方核验身份并领取新码。' }}</p>
      <label class="field">登录账号<input v-model.trim="username" :readonly="change" maxlength="40" required autocomplete="username" autocapitalize="none"></label>
      <label v-if="change" class="field">当前密码<input v-model="original" type="password" maxlength="64" required autocomplete="current-password"></label>
      <label v-else class="field">一次性激活码<input v-model.trim="code" maxlength="64" required autocomplete="one-time-code" autocapitalize="none" :spellcheck="false" placeholder="请粘贴或输入激活码"></label>
      <label class="field">新密码<input v-model="password" type="password" required maxlength="64" autocomplete="new-password" placeholder="至少 12 个字符，避免简单重复"></label>
      <label class="field">确认新密码<input v-model="confirmation" type="password" required maxlength="64" autocomplete="new-password"></label>
      <div v-if="error" class="error" role="alert">{{error}}</div>
      <button class="btn" type="submit" :disabled="busy"><KeyRound :size="18"/>{{busy?'正在保存…':change?'修改并重新登录':'设置密码并激活'}}</button>
    </form>
  </Modal>
</template>
<style scoped>
.muted{background:var(--soft);border-radius:12px;padding:12px;color:var(--g);font-size:14px}
input[readonly]{background:var(--bg)}
</style>
