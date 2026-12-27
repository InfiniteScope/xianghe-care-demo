<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import { BedSingle, CalendarDays, ContactRound, HeartHandshake, History, IdCard, LogOut, PhoneCall, Search, UserRound } from 'lucide-vue-next'
import Modal from '../../components/Modal.vue'
import { api, toast } from '../../api'
import type { Stay } from '../../types'
import { codeOf, displayTime, newestFirst, stayCode } from './people'
import Differences from './Differences.vue'
import Discharge from './Discharge.vue'
import Inquiry from './Inquiry.vue'
import Phone from './Phone.vue'

const props = defineProps<{ stay: Stay; visits: Stay[] }>()
const emit = defineEmits<{ close: []; readmit: [stay: Stay] }>()
const selected = ref(props.stay)
const history = computed(() => props.visits.filter(s => s.personId === props.stay.personId).sort(newestFirst))
const canReturn = computed(() => history.value[0]?.id === selected.value.id && !!selected.value.dischargedAt)
const titles = { view: '长者档案', discharge: '确认退住', inquiry: '护理代查', phone: '变更号码', share: '核实家属授权' }
type Step = keyof typeof titles
const step = ref<Step>('view')
const title = computed(() => step.value === 'share' && selected.value.shared ? '停止家属共享' : titles[step.value])
const checked = ref(false)
const answering = ref(false)
const busy = ref(false)
const error = ref('')
const top = ref<HTMLElement>()
const alert = ref<HTMLElement>()

async function show(next: Step, visit = selected.value) {
  if (busy.value) return
  selected.value = visit
  step.value = next
  checked.value = false
  answering.value = false
  error.value = ''
  await nextTick()
  top.value?.closest('dialog')?.scrollTo(0, 0)
  top.value?.focus({ preventScroll: true })
}

async function submit(body: object) {
  const action = step.value
  if (busy.value || action === 'view' || action === 'inquiry') return
  const current = selected.value
  if (action === 'share' && (!current.familyName || !checked.value)) return
  if (current.dischargedAt && action !== 'phone') return
  busy.value = true
  error.value = ''
  try {
    await api('/stays/' + current.id + '/' + action, body)
    if (action === 'discharge') toast(current.name + ' 已退住，' + current.bed + ' 床已释放')
    else if (action === 'phone') toast('已更新本单留存号码，请用新号码回拨核验')
    else toast(current.shared ? '已停止家属共享' : '已为 ' + current.familyName + ' 开启本次入住共享')
    emit('close')
  } catch (e) {
    error.value = (e as Error).message
    checked.value = false
    await nextTick()
    alert.value?.focus()
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <Modal :title="title" @close="!busy && emit('close')">
    <div class="stack details">
      <div v-if="!answering" ref="top" tabindex="-1" class="identity">
        <div class="split">
          <h2>{{ selected.name }}</h2>
          <span :class="['tag', { ended: !!selected.dischargedAt }]">{{ selected.dischargedAt ? '已退住' : '在住' }}</span>
        </div>
        <p>{{ codeOf(selected.personId) }} · {{ selected.gender }} · {{ selected.age }} 岁 · {{ selected.level }}</p>
        <div class="keyline">
          <strong>入住单 {{ stayCode(selected.id) }}</strong>
          <span class="row"><BedSingle :size="17"/>{{ selected.bed }} 床</span>
          <span>{{ selected.admittedAt.slice(0,10) }} 入住</span>
        </div>
      </div>
      <p v-if="error" class="error" tabindex="-1" ref="alert" role="alert">{{ error }}</p>
      <div v-if="step === 'view'" :key="selected.id" class="stack detail-view">
        <div class="facts">
          <div class="split"><span><IdCard :size="17"/>模拟证件号</span><strong>{{ selected.documentNo }}</strong></div>
          <div class="split"><span><UserRound :size="17"/>责任护理员</span>{{ selected.nurse }}</div>
          <div class="split"><span><CalendarDays :size="17"/>入住经办</span>{{ selected.admittedBy }}</div>
          <template v-if="selected.dischargedAt">
            <div class="split"><span>实际搬离日</span>{{ selected.movedOutOn || '未记录' }}</div>
            <div class="split"><span>退住办结</span>{{ displayTime(selected.dischargedAt) }} · {{ selected.dischargedBy }}</div>
          </template>
        </div>
        <div class="contacts">
          <div class="row">
            <ContactRound :size="20"/>
            <div>
              <strong>登记家属 · {{ selected.contactName }}</strong>
              <p>{{ selected.contactPhone }}</p>
            </div>
            <button class="link" @click="show('phone')"><PhoneCall :size="16"/>变更号码</button>
          </div>
          <div v-if="selected.familyName && !selected.dischargedAt" class="row">
            <HeartHandshake :size="20"/>
            <div>
              <strong>自助账号 · {{ selected.familyName }}</strong>
              <p>{{ selected.shared ? '已共享本次入住信息' : '暂未共享' }}</p>
            </div>
            <button class="link" @click="show('share')">{{ selected.shared ? '停止共享' : '核实授权' }}</button>
          </div>
        </div>
        <div class="row buttons">
          <button type="button" class="btn" @click="show('inquiry')"><Search :size="17"/>护理代查</button>
          <button v-if="!selected.dischargedAt" type="button" class="btn outline out" @click="show('discharge')">
            <LogOut :size="17"/>办理退住
          </button>
          <button v-else-if="canReturn" type="button" class="btn outline" @click="emit('readmit', selected)">再次入住</button>
        </div>
        <Differences v-if="selected.dischargedAt" :stay-id="selected.id" />
        <section v-if="history.length > 1" class="history">
          <h3 class="row"><History :size="17"/>历次入住 · {{ history.length }} 张单</h3>
          <button v-for="visit in history" :key="visit.id" class="split"
            :aria-pressed="visit.id === selected.id" @click="show('view', visit)">
            <strong>{{ stayCode(visit.id) }}</strong>
            <span>{{ visit.bed }} 床</span>
            <span>{{ visit.admittedAt.slice(0,10) }} 入住</span>
            <span>{{ visit.id === selected.id ? '当前单' : '查看' }}</span>
          </button>
        </section>
      </div>
      <Discharge v-else-if="step === 'discharge'" :stay="selected" :busy="busy" @submit="submit" @cancel="show('view')" />
      <Inquiry v-else-if="step === 'inquiry'" :stay="selected" @back="show('view')" @answering="answering = $event" />
      <Phone v-else-if="step === 'phone'" :stay="selected" :busy="busy" @submit="submit" @cancel="show('view')" />
      <form v-else class="stack" @submit.prevent="submit({ enabled: !selected.shared })">
        <p class="notice">
          {{ selected.shared
            ? '停止共享后，' + selected.familyName + ' 将无法继续查看本次入住的资料。'
            : '仅向 ' + selected.familyName + ' 共享本次入住的基本资料与照护摘要。请当面核实长者意愿和家属身份。' }}
        </p>
        <label class="row verify">
          <input v-model="checked" type="checkbox" required :disabled="busy">
          {{ selected.shared ? '已核实长者要求停止共享' : '已核实家属身份及长者本次授权' }}
        </label>
        <div class="row buttons">
          <button type="button" class="btn outline" :disabled="busy" @click="show('view')">取消</button>
          <button type="submit" class="btn" :class="{ danger: selected.shared }" :disabled="!checked || busy">
            {{ selected.shared ? '确认停止' : '确认授权' }}
          </button>
        </div>
      </form>
    </div>
  </Modal>
</template>

<style scoped>
.details { overflow-wrap: anywhere; }
.identity { background: var(--soft); border-radius: 16px; padding: 13px 16px; scroll-margin-top: 85px; }
.identity:focus { outline: none; }
.identity h2 { font-size: 21px; }
.identity .tag { flex-shrink: 0; background: white; }
.identity .ended { color: #885918; background: #fff4da; }
.identity p, .contacts p { color: var(--sub); font-size: 14px; margin-top: 2px; }
.keyline { display: flex; flex-wrap: wrap; gap: 5px 14px; font-size: 14px; color: var(--strong); border-top: 1px solid #19614924; padding-top: 9px; margin-top: 9px; }
.keyline .row { gap: 5px; }
.error { scroll-margin-top: 100px; }
.facts { display: grid; gap: 8px; font-size: 15px; }
.facts span { display: flex; gap: 7px; align-items: center; color: var(--sub); flex-shrink: 0; }
.facts .split { text-align: right; }
.contacts { border-block: 1px solid var(--line); font-size: 15px; }
.contacts > .row { padding: 11px 0; }
.contacts .row + .row { border-top: 1px solid var(--line); }
.contacts .link { margin-left: auto; flex-shrink: 0; font-size: 14px; min-height: 42px; }
.contacts svg, .history svg { color: var(--g); }
.notice { background: var(--bg); padding: 14px; border-radius: 12px; }
.verify { cursor: pointer; font-weight: 600; min-height: 44px; }
.buttons { justify-content: end; }
.buttons .btn { flex: 1; }
.buttons .out { border-color: #ebc7bc; color: #963f2c; }
.history { display: grid; gap: 6px; }
.history h3 { font-size: 16px; margin-bottom: 4px; }
.history .split { background: var(--bg); border-radius: 11px; font-size: 14px; gap: 4px 10px; padding: 10px 12px; flex-wrap: wrap; min-height: 44px; }
.history button[aria-pressed=true] { background: var(--soft); color: var(--strong); }
.history button:last-child { margin-bottom: 1px; }
.history button span:last-child { color: var(--g); font-weight: 600; }
@media(max-width: 375px) {
  .buttons .btn { padding-inline: 7px; }
  .contacts .link svg { display: none; }
}
@media(prefers-reduced-motion:no-preference) {
  .detail-view, .details > form { animation: reveal .16s ease-out; }
  @keyframes reveal { from { opacity: .3; transform: translateY(4px); } }
}
</style>
