<script setup lang="ts">
import { ref } from 'vue'
import { Check, Copy, ShieldCheck } from 'lucide-vue-next'
import type { Invite } from '../../types'

const props = defineProps<{ invite: Invite }>()
defineEmits<{ close: [] }>()
const code = ref<HTMLElement>()
const copied = ref(false)
const manual = ref(false)

async function copyCode() {
  try {
    await navigator.clipboard.writeText(props.invite.code)
    copied.value = true
    manual.value = false
  } catch {
    // 局域网 HTTP 或权限受限时仍可手动复制，只选中激活码。
    copied.value = false
    manual.value = true
    const selection = window.getSelection()
    if (selection && code.value) selection.selectAllChildren(code.value)
  }
}
</script>

<template>
  <div class="stack">
    <div>
      <p class="row"><ShieldCheck :size="20"/>登录账号 <strong>{{ invite.username }}</strong></p>
      <p class="muted">激活码仅在此处显示一次，关闭后无法找回。</p>
    </div>
    <div class="receipt">
      <span>一次性激活码</span>
      <code ref="code">{{ invite.code }}</code>
      <button type="button" class="btn outline" @click="copyCode">
        <Check v-if="copied" :size="17"/><Copy v-else :size="17"/>
        <span aria-live="polite">{{ copied ? '已复制激活码' : '复制激活码' }}</span>
      </button>
      <p v-if="manual" role="status">请长按或选中激活码手动复制。</p>
      <p>有效至 {{ invite.expiresAt.slice(0, 19).replace('T', ' ') }}（北京时间）</p>
    </div>
    <p class="muted">请当面核实本人身份。账号与激活码分开交付，激活码请当面告知或通过独立的私密渠道发送，避免截图或群发。</p>
    <button type="button" class="btn" @click="$emit('close')">我已知晓</button>
  </div>
</template>

<style scoped>
.row{flex-wrap:wrap;gap:5px 9px;margin-bottom:5px}
.row svg{color:var(--g)}
.muted,.receipt{font-size:14px}
.receipt{display:grid;grid-template-columns:minmax(0,1fr);justify-items:center;gap:10px;text-align:center;color:var(--strong);padding:20px 12px;border-radius:16px;background:linear-gradient(145deg,var(--soft),#f4f8f3);border:1px solid #d4e8da;container-type:inline-size}
code{font:600 19px/1.5 ui-monospace,monospace;user-select:all;word-break:break-all;max-width:100%}
@container (max-width:400px){code{max-width:min(100%,16.2ch);font-size:20px}}
.receipt p{margin-top:3px;color:var(--sub)}
</style>
