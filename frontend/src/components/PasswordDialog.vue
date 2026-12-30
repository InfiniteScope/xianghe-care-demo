<script setup lang="ts">
import { ref } from 'vue'
import { KeyRound } from 'lucide-vue-next'
import { api } from '../api'
import Modal from './Modal.vue'
const props=defineProps<{change?:boolean; reset?:boolean; username:string}>()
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
  <Modal :title="change?'修改密码':reset?'重置密码':'首次注册'" @close="!busy && emit('close')">
    <form class="stack" @submit.prevent="submit">
      <p v-if="change" class="muted">修改后，所有设备都需要重新登录。</p>
      <div v-else class="guidance">
        <p v-if="reset">请联系院方管理员核验身份，领取新的激活码。设置新密码后，请重新登录。</p>
        <p v-else>请使用院方交给您的账号和一次性激活码，设置自己的登录密码。</p>
        <details>
          <summary>{{reset?'激活码过期或遗失了？':'还没有账号或激活码？'}}</summary>
          <p v-if="reset">重置码请由院方管理员重新发放。每次发放后旧码失效，新码 24 小时内有效。</p>
          <template v-else>
            <p><b>长者</b>　入住后已为您预留账号。请到本院前台核验身份并领取激活码，暂时不用手机也可正常接受照护。</p>
            <p><b>家属</b>　请到前台核验关系并关联自己的账号，获得本次入住授权后即可查看。</p>
            <p><b>工作人员</b>　请联系本院管理员开通对应岗位。</p>
            <p>激活码 24 小时内有效，过期后请联系发放人重发。曾注册过的长者可沿用原账号。</p>
          </template>
        </details>
      </div>
      <label class="field">登录账号<input v-model.trim="username" :readonly="change" maxlength="40" required autocomplete="username" autocapitalize="none"></label>
      <label v-if="change" class="field">当前密码<input v-model="original" type="password" maxlength="64" required autocomplete="current-password"></label>
      <label v-else class="field">一次性激活码<input v-model.trim="code" maxlength="64" required autocomplete="one-time-code" autocapitalize="none" :spellcheck="false" placeholder="请粘贴或输入激活码"></label>
      <label class="field">新密码<input v-model="password" type="password" required maxlength="64" autocomplete="new-password" placeholder="至少 12 个字符，避免简单重复"></label>
      <label class="field">确认新密码<input v-model="confirmation" type="password" required maxlength="64" autocomplete="new-password"></label>
      <div v-if="error" class="error" role="alert">{{error}}</div>
      <button class="btn" type="submit" :disabled="busy"><KeyRound :size="18"/>{{busy?'正在保存…':change?'修改并重新登录':reset?'确认重置密码':'完成注册并激活'}}</button>
    </form>
  </Modal>
</template>
<style scoped>
.muted{background:var(--soft);border-radius:12px;padding:12px;color:var(--g);font-size:14px}
.guidance{padding:14px 16px 6px;background:var(--soft);border-radius:14px;font-size:16px;line-height:1.65}
.guidance summary{cursor:pointer;color:var(--g);font-weight:650;padding-block:9px}
.guidance details p{margin-bottom:9px}
input[readonly]{background:var(--bg)}
</style>
