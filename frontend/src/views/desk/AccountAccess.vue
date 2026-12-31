<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, shallowRef } from 'vue'
import { ArrowLeft, HeartHandshake, KeyRound, Plus, RefreshCw, UserRound } from 'lucide-vue-next'
import { api } from '../../api'
import type { AccessInfo, Invite, Stay } from '../../types'
import InviteReceipt from '../staff/InviteReceipt.vue'
import AccessEditor from './AccessEditor.vue'
import { accountHint, scopeNames, statusOf, type AccessAction } from './access'

const props = defineProps<{ stay: Stay }>()
const emit = defineEmits<{ busy: [value: boolean]; delivering: [value: boolean]; back: [] }>()
const info = shallowRef<AccessInfo>()
const edit = shallowRef<AccessAction>()
const invite = shallowRef<Invite>()
const loading = ref(false)
const error = ref('')
const conflict = ref(false)
const message = ref('')
const panel = ref<HTMLElement>()

async function refresh() {
  if (loading.value || props.stay.dischargedAt) return
  loading.value = true
  error.value = ''
  try {
    info.value = await api<AccessInfo>('/stays/' + props.stay.id + '/access')
  } catch (e) {
    info.value = undefined
    error.value = (e as Error).message
  } finally {
    loading.value = false
  }
}

async function focusPanel() {
  await nextTick()
  panel.value?.closest('dialog')?.scrollTo(0, 0)
  panel.value?.focus({ preventScroll: true })
}

function open(action?: AccessAction) {
  conflict.value = false
  edit.value = action
  message.value = ''
  void focusPanel()
}

function completed(text: string, ticket?: Invite) {
  edit.value = undefined
  message.value = text
  // The invite is only in the POST response. A failed refresh must not discard it.
  invite.value = ticket
  emit('delivering', !!ticket)
  void refresh()
  void focusPanel()
}

function dismiss() {
  if (!invite.value) return
  invite.value = undefined
  emit('delivering', false)
  void focusPanel()
}

onMounted(() => {
  void refresh()
  window.addEventListener('pagehide', dismiss)
})
onBeforeUnmount(() => {
  window.removeEventListener('pagehide', dismiss)
  invite.value = undefined
})
</script>

<template>
  <div ref="panel" class="access stack" tabindex="-1">
    <template v-if="invite">
      <p class="info">请本人在登录页选择“首次注册”，在 24 小时内使用新码激活并设置密码。</p>
      <InviteReceipt :invite="invite" @close="dismiss"/>
    </template>
    <AccessEditor v-else-if="edit && info" :action="edit" :stay="stay" :families="info.families"
      @busy="emit('busy', $event)" @cancel="open()" @complete="completed" @conflict="conflict = true; completed($event)"/>
    <template v-else>
      <div class="split nav">
        <button class="link" @click="emit('back')"><ArrowLeft :size="16"/>返回档案</button>
        <button class="link" :disabled="loading" @click="refresh"><RefreshCw :size="15"/>刷新账号</button>
      </div>
      <p v-if="message" :role="conflict ? 'alert' : 'status'" :class="conflict ? 'error' : 'good'">{{ message }}</p>
      <p v-if="loading" class="muted" role="status">正在读取账号与授权…</p>
      <p v-else-if="error" class="error" role="alert">{{ error }} <button class="link" @click="refresh">重试</button></p>
      <template v-else-if="info">
        <section class="stack accounts">
          <h3 class="row"><UserRound :size="18"/>长者本人</h3>
          <div v-if="info.elder" class="person elder">
            <div class="split who">
              <strong>{{ info.elder.name }}</strong>
              <span class="tag" :class="{ pending: !info.elder.activated }">{{ statusOf(info.elder) }}</span>
            </div>
            <p class="muted">用户名　<span class="username">{{ info.elder.username }}</span></p>
            <p v-if="!info.elder.active || !info.elder.activated" class="muted">{{ accountHint(info.elder) }}</p>
            <p v-if="info.elder.firstInviteIssued === false" class="muted">暂不激活也可接受护理，由前台核验代查。</p>
            <button v-if="info.elder.active && !info.elder.activated && !info.elder.resetPending" class="link"
              @click="open({kind:'resend', account: info.elder})"><KeyRound :size="15"/>{{ info.elder.firstInviteIssued === false ? '发放激活码' : '重发激活码' }}</button>
          </div>
          <div v-else class="split person new">
            <p class="muted">尚未开通，按本人意愿办理。不使用手机也可由前台核验代查。</p>
            <button class="btn outline" @click="open({kind:'elder'})"><Plus :size="16"/>开通长者账号</button>
          </div>
        </section>
        <section class="stack accounts">
          <div class="split">
            <h3 class="row"><HeartHandshake :size="19"/>家属账号</h3>
            <button class="btn" @click="open({kind:'family'})"><Plus :size="16"/>添加家属</button>
          </div>
          <p class="muted">登记回拨联系人不会自动开通查阅。每位家属需单独授权，退住后本次共享终止。</p>
          <p v-if="!info.families.length" class="person muted">尚未关联家属，可新建账号或关联已有账号。</p>
          <article v-for="family in info.families" :key="family.id" class="person family"
            :aria-label="family.name + ' · ' + family.username">
            <div class="split who">
              <strong>{{ family.name }}<span v-if="family.kinship"> · {{ family.kinship }}</span></strong>
              <span class="tag" :class="{ pending: !family.activated }">{{ statusOf(family) }}</span>
            </div>
            <p class="muted">用户名　{{ family.username }}</p>
            <p v-if="!family.active || !family.activated" class="muted">{{ accountHint(family) }}</p>
            <p class="scope">本次查阅　<strong>{{ scopeNames[family.scope ?? 'NONE'] }}</strong></p>
            <div class="row operations">
              <button v-if="family.active && !family.activated && !family.resetPending" class="link"
                @click="open({kind:'resend', account:family})"><KeyRound :size="15"/>{{ family.firstInviteIssued === false ? '发放激活码' : '重发激活码' }}</button>
              <button v-if="(family.active && family.activated) || family.scope" class="link"
                @click="open({kind:'scope', account:family})">设置授权</button>
              <button class="link unlink" @click="open({kind:'unlink', account:family})">解除关系</button>
            </div>
          </article>
        </section>
      </template>
    </template>
  </div>
</template>

<style scoped>
.access { gap: 14px; min-width: 0; overflow-wrap: anywhere; }
.access:focus { outline: none; }
.nav { margin-block: -6px; }
.nav .link, .person .link { min-height: 40px; }
.accounts { gap: 9px; }
.accounts + .accounts { padding-top: 14px; border-top: 1px solid var(--line); }
.accounts h3 { font-size: 16px; color: var(--strong); gap: 7px; }
.accounts .btn { padding: 6px 12px; min-height: 42px; }
.access .link, .access .btn { font-size: 14px; }
.accounts p, .info, .good { font-size: 14px; }
.info, .good { color: var(--strong); background: var(--soft); padding: 11px 14px; border-radius: 12px; }
.person { padding: 12px 14px; border: 1px solid var(--line); border-radius: 15px; min-width: 0; }
.elder, .new { background: var(--bg); border-color: var(--bg); }
.new { flex-wrap: wrap; gap: 6px; }
.who .tag { flex-shrink: 0; }
.pending { color: #74490c; background: #fff1d8; }
.who + p, .scope { margin-top: 4px; }
.scope strong { color: var(--strong); }
.family { padding-bottom: 4px; }
.operations { margin-top: 9px; border-top: 1px solid var(--line); flex-wrap: wrap; gap: 0 13px; }
.unlink { color: #994730; margin-left: auto; }
@media (max-width: 380px) {
  .accounts .btn { padding-inline: 9px; }
  .person { padding-inline: 10px; }
  .new .btn { width: 100%; }
}
</style>
