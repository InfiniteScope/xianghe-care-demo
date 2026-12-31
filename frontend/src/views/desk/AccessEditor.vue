<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { ShieldCheck } from 'lucide-vue-next'
import { api, RequestError } from '../../api'
import type { Invite, LinkedAccount, Scope, Stay } from '../../types'
import { scopeNames, usernameIssue, type AccessAction } from './access'

const props = defineProps<{ action: AccessAction; stay: Stay; families: LinkedAccount[] }>()
const emit = defineEmits<{
  conflict: [message: string]
  cancel: []
  busy: [value: boolean]
  complete: [text: string, invite?: Invite]
}>()
const kind = props.action.kind
const account = 'account' in props.action ? props.action.account : undefined
const firstIssue = kind === 'resend' && account?.firstInviteIssued === false
const username = ref('')
const name = ref('')
const kinship = ref('')
const existing = ref(false)
const scope = ref<Scope | 'NONE'>(account?.scope ?? 'NONE')
const verified = ref(false)
const busy = ref(false)
const error = ref('')
const alert = ref<HTMLElement>()
const scopes = [
  { id:'PROFILE', title:scopeNames.PROFILE, note:'仅查看本次入住的基本信息。' },
  { id:'CARE', title:scopeNames.CARE, note:'另可查阅本次护理摘要，不含内部备注。' },
  { id:'NONE', title:'停止共享', note:'该家属无法再查阅本次入住信息，保留关联。' }
] as const
const instructions = {
  elder: '已核实长者本人身份与开户意愿',
  family: '已核实家属身份、亲属关系及长者本人同意',
  resend: firstIssue ? '已核实账号本人身份与激活意愿' : '已核实账号本人身份及重发意愿',
  scope: '已核实接收人身份和长者本次授权意愿',
  unlink: '已核实身份及长者本人解除关系的意愿'
}
const titles = {
  elder: '开通长者账号', family: '添加家属', resend: firstIssue ? '发放激活码' : '重发激活码', scope: '设置授权', unlink: '解除关系'
}
const label = computed(() => {
  if (kind === 'elder') return '确认开通'
  if (kind === 'family') return existing.value ? '确认关联' : '创建并关联'
  if (kind === 'resend') return firstIssue ? '确认发放' : '确认重发'
  if (kind === 'unlink') return '确认解除'
  return scope.value === 'NONE' ? '确认停止共享' : '保存授权'
})
const unavailable = computed(() => {
  if (kind === 'resend') return !account?.active || account.activated
  if (kind !== 'scope') return false
  if (scope.value === (account?.scope ?? 'NONE')) return true
  return scope.value !== 'NONE' && (!account?.active || !account.activated)
})

watch([name, username, kinship, existing, scope], () => {
  verified.value = false
  error.value = ''
}, { flush: 'sync' })

function invalid() {
  if (kind !== 'elder' && kind !== 'family') return ''
  const issue = usernameIssue(username.value)
  if (issue) return issue
  if (kind === 'elder') return ''
  if (!name.value || name.value.length > 40) return '请填写 1 至 40 字的家属姓名。'
  if (!kinship.value || kinship.value.length > 16) return '请填写 1 至 16 字的亲属关系。'
  if (props.families.some(a => a.username.toLowerCase() === username.value.toLowerCase())) {
    return '这位家属已有关联，请返回列表核对。'
  }
  return ''
}

async function submit() {
  if (busy.value || unavailable.value || !verified.value || props.stay.dischargedAt) return
  error.value = invalid()
  if (error.value) {
    await nextTick()
    alert.value?.focus()
    return
  }
  const base = '/stays/' + props.stay.id
  busy.value = true
  emit('busy', true)
  try {
    if (kind === 'elder') {
      const receipt = await api<Invite>(base + '/elder', { username: username.value, verified: true })
      emit('complete', '已开通长者账号，激活后即可使用。', receipt)
    } else if (kind === 'family') {
      const receipt = await api<Invite | undefined>(base + '/families', {
        username: username.value, name: name.value, kinship: kinship.value,
        existing: existing.value, verified: true
      })
      emit('complete', '已关联 ' + name.value + '。账号激活后可按本次意愿设置授权。', receipt)
    } else if (account) {
      const path = base + '/access/' + account.id
      if (kind === 'resend') {
        const receipt = await api<Invite>(path + '/invite', { verified: true })
        emit('complete', firstIssue ? '已发放激活码，请本人完成首次注册。' : '已重发激活码，请使用新码激活。', receipt)
      } else if (kind === 'scope') {
        await api(path, { scope: scope.value, verified: true, accessVersion: account.accessVersion })
        emit('complete', account.name + ' · ' + scopeNames[scope.value])
      } else {
        await api(path + '/unlink', { verified: true, accessVersion: account.accessVersion })
        emit('complete', '已解除与 ' + account.name + ' 的关联并停止共享。')
      }
    }
  } catch (e) {
    verified.value = false
    if (e instanceof RequestError && (e.status === 409 || e.status === 404) && (kind === 'scope' || kind === 'unlink')) {
      emit('conflict', e.message)
    } else if (e instanceof RequestError && e.status === 0) {
      // Re-read state after a timeout before offering a retry or a new activation code.
      emit('complete', '连接中断，未能确认办理结果。请核对最新列表，激活码遗失时可重发。')
    } else {
      error.value = (e as Error).message
      await nextTick()
      alert.value?.focus()
    }
  } finally {
    busy.value = false
    emit('busy', false)
  }
}
</script>

<template>
  <form class="stack editor" autocomplete="off" novalidate @submit.prevent="submit">
    <h3 class="row"><ShieldCheck :size="19"/>{{ titles[kind] }}</h3>
    <div v-if="kind === 'family'" role="group" class="method" aria-label="关联方式">
      <button type="button" :disabled="busy" :aria-pressed="!existing" @click="existing = false">新建账号</button>
      <button type="button" :disabled="busy" :aria-pressed="existing" @click="existing = true">关联已有账号</button>
    </div>
    <template v-if="kind === 'elder' || kind === 'family'">
      <p v-if="kind === 'elder'" class="muted">为 {{ stay.name }} 本人开通。交付激活码后，由长者在登录页选择“首次注册”并设置密码。</p>
      <p v-else class="muted">{{ existing ? '请核准已有家属账号的用户名与姓名。' : '为家属创建独立账号，激活后方可授权。' }}关联不会自动共享或变更回拨联系人。</p>
      <label class="field">用户名
        <input v-model.trim="username" type="text" required :disabled="busy" maxlength="32"
          autocapitalize="none" :spellcheck="false" :placeholder="existing ? '输入已有用户名' : '英文字母开头，4 至 32 位'">
      </label>
      <div v-if="kind === 'family'" class="fields">
        <label class="field">家属姓名
          <input v-model.trim="name" type="text" required :disabled="busy" maxlength="40" placeholder="输入模拟姓名">
        </label>
        <label class="field">与长者关系
          <input v-model.trim="kinship" type="text" required :disabled="busy" maxlength="16" placeholder="如女儿、配偶">
        </label>
      </div>
    </template>
    <template v-else-if="account">
      <div class="recipient">
        <strong>{{ account.name }}<span v-if="account.kinship"> · {{ account.kinship }}</span></strong>
        <p>用户名　{{ account.username }}</p>
      </div>
      <p v-if="firstIssue">请单独交付给账号本人。本人在登录页选择“首次注册”并设置密码后才可登录。</p>
      <p v-else-if="kind === 'resend'">重发后请使用新激活码。请将新码单独交给账号本人。</p>
      <p v-else-if="kind === 'unlink'" class="caution">解除后，这位家属将立即失去对这位长者的查阅权限。家属账号及回拨联系人不变。</p>
      <div v-else class="stack choices" role="radiogroup" aria-label="本次查阅范围">
        <label v-for="opt in scopes" :key="opt.id" :class="{ chosen: scope === opt.id }">
          <input v-model="scope" type="radio" name="scope" :value="opt.id" :aria-label="opt.title"
            :disabled="busy || (opt.id !== 'NONE' && (!account.activated || !account.active))">
          <span><strong>{{ opt.title }}</strong><small>{{ opt.note }}</small></span>
        </label>
      </div>
    </template>
    <label class="row verify">
      <input v-model="verified" type="checkbox" :disabled="busy" required>
      {{ instructions[kind] }}
    </label>
    <p v-if="error" class="error" ref="alert" role="alert" tabindex="-1">{{ error }}</p>
    <div class="row buttons">
      <button type="button" class="btn outline" :disabled="busy" @click="emit('cancel')">取消</button>
      <button type="submit" class="btn" :class="{ danger: kind === 'unlink' || (kind === 'scope' && scope === 'NONE') }"
        :disabled="busy || !verified || unavailable">{{ busy ? '正在办理…' : label }}</button>
    </div>
  </form>
</template>

<style scoped>
.editor { gap: 13px; }
.editor h3 { font-size: 17px; color: var(--strong); }
.editor p, .verify { font-size: 15px; }
.method, .fields { display: grid; grid-template-columns: repeat(2, minmax(0,1fr)); gap: 10px; }
.method { padding: 4px; border-radius: 14px; background: var(--bg); gap: 3px; }
.method button { min-height: 42px; border-radius: 11px; font-size: 15px; font-weight: 600; color: var(--sub); }
.method button[aria-pressed=true] { background: var(--g); color: white; }
.editor .field { font-size: 14px; }
.editor .field input { font-size: 16px; }
.recipient { padding: 11px 14px; background: var(--bg); border-radius: 12px; }
.recipient p { font-size: 14px; color: var(--sub); margin-top: 3px; }
.choices { gap: 8px; }
.choices label { display: flex; gap: 10px; align-items: center; border: 1px solid var(--line); padding: 11px; border-radius: 13px; cursor: pointer; }
.choices label.chosen { background: var(--soft); border-color: #84c1a9; }
.choices input { width: 18px; height: 18px; margin: 0; }
.choices small { color: var(--sub); display: block; font-size: 14px; margin-top: 2px; }
.verify { min-height: 44px; font-weight: 550; cursor: pointer; }
.verify input { margin: 0; }
.caution { color: #834427; }
.buttons { justify-content: end; flex-wrap: wrap; }
@media(max-width: 380px) {
  .fields { grid-template-columns: minmax(0,1fr); }
  .buttons .btn { padding-inline: 11px; }
}
@media(prefers-reduced-motion:no-preference) {
  .editor { animation: appear .18s var(--ease); }
}
</style>
