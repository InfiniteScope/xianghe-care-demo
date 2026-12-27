<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { ClipboardList, PhoneCall, Search } from 'lucide-vue-next'
import type { Care, Stay } from '../../types'
import { api } from '../../api'
import { displayTime, documentPattern, phonePattern, today } from './people'

type Answer = Pick<Care, 'happenedAt' | 'kind' | 'author'>
const props = defineProps<{ stay: Stay }>()
const emit = defineEmits<{ back: []; answering: [visible: boolean] }>()
const day = ref(props.stay.movedOutOn || props.stay.dischargedAt?.slice(0,10) || today())
const documentNo = ref('')
const forFamily = ref(false)
const contactName = ref('')
const callbackPhone = ref('')
const callbackConfirmed = ref(false)
const result = ref<Answer[]>()
const answering = computed(() => !!result.value && forFamily.value)
watch(answering, value => emit('answering', value))
const response = ref<HTMLElement>()
const error = ref('')
const busy = ref(false)

// Never leave an earlier answer visible after any identity, mode or date change.
watch([day, documentNo, contactName, callbackPhone, forFamily, callbackConfirmed], () => {
  result.value = undefined
  error.value = ''
}, { flush: 'sync' })
watch([documentNo, contactName, callbackPhone, forFamily], () => {
  callbackConfirmed.value = false
}, { flush: 'sync' })

const problem = computed(() => {
  if (!documentPattern.test(documentNo.value)) return '请手动输入长者的模拟证件号，以 SIM- 开头。'
  if (!day.value || day.value > today()) return '请核对护理日期。'
  if (forFamily.value) {
    if (!contactName.value) return '请填写登记家属姓名。'
    if (!phonePattern.test(callbackPhone.value)) return '请填写实际回拨的 6 至 15 位模拟号码。'
    if (!callbackConfirmed.value) return '请先回拨原留存号码，核实登记家属本人。'
  }
  return ''
})

async function inquire() {
  if (busy.value) return
  result.value = undefined
  error.value = problem.value
  if (error.value) return
  const family = forFamily.value ? { contactName: contactName.value, callbackPhone: callbackPhone.value,
    callbackConfirmed: callbackConfirmed.value } : {}
  busy.value = true
  try {
    result.value = await api<Answer[]>('/stays/' + props.stay.id + '/inquiry', {
      documentNo: documentNo.value, day: day.value, forFamily: forFamily.value, ...family
    })
    await nextTick()
    response.value?.focus()
  } catch (e) {
    callbackConfirmed.value = false
    error.value = (e as Error).message
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <form class="stack inquiry" autocomplete="off" novalidate @submit.prevent="inquire">
    <template v-if="!answering">
      <div class="inputs">
        <label class="field">模拟证件号
          <input v-model.trim="documentNo" aria-label="模拟证件号" placeholder="手动输入 SIM-…" :disabled="busy" maxlength="28" required>
        </label>
        <label class="field">护理日期
          <input v-model="day" type="date" aria-label="护理日期" :disabled="busy" :max="today()" required>
        </label>
      </div>
      <label class="row check">
        <input v-model="forFamily" type="checkbox" :disabled="busy">
        向家属答复
      </label>
      <div v-if="forFamily" class="family stack">
        <p><PhoneCall :size="17"/>请回拨留存号码 {{ stay.contactPhone }}，核对来电人身份。</p>
        <div class="inputs">
          <label class="field">家属姓名
            <input v-model.trim="contactName" :disabled="busy" maxlength="40" placeholder="来电人姓名" required>
          </label>
          <label class="field">实际回拨号码
            <input v-model.trim="callbackPhone" :disabled="busy" maxlength="15" type="tel" inputmode="numeric" placeholder="6 至 15 位数字" required>
          </label>
        </div>
        <label class="row check">
          <input v-model="callbackConfirmed" type="checkbox" :disabled="busy" required>
          已回拨留存号码并确认本人
        </label>
      </div>
      <p v-else class="muted">仅供院内核对。家属来询时请先勾选上方选项并回拨核验。</p>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
      <div class="row buttons">
        <button type="button" class="btn outline" :disabled="busy" @click="emit('back')">返回档案</button>
        <button class="btn" type="submit" :disabled="busy"><Search :size="17"/>{{ busy ? '正在核验…' : '查询护理' }}</button>
      </div>
    </template>
    <section v-if="result" class="answer" tabindex="-1" ref="response" aria-live="polite">
      <h3 class="row"><ClipboardList :size="18"/>{{ forFamily ? '家属答复' : '院内核对' }}</h3>
      <p v-if="!result.length" class="muted">本张入住单在所选日期没有护理记录。</p>
      <ul v-else>
        <li v-for="(record, index) in result" :key="index">
          <time>{{ displayTime(record.happenedAt) }}</time>
          <strong>{{ record.kind }}</strong>
          <span>执行人 {{ record.author }}</span>
        </li>
      </ul>
    </section>
    <div v-if="answering" class="row buttons">
      <button type="button" class="btn outline" @click="callbackConfirmed = false">重新核验</button>
      <button type="button" class="btn" @click="emit('back')">返回档案</button>
    </div>
  </form>
</template>

<style scoped>
.inquiry { gap: 12px; }
.inputs { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px; }
.inquiry .field { font-size: 14px; }
.inquiry .field input { font-size: 16px; }
.check { min-height: 42px; font-weight: 600; cursor: pointer; }
.check input { margin: 0; }
.family { padding: 13px 15px; background: var(--soft); color: var(--strong); border-radius: 15px; gap: 9px; }
.family p { display: flex; gap: 8px; align-items: center; }
.inquiry p { font-size: 14px; }
.buttons { justify-content: end; flex-wrap: wrap; }
.answer { border-radius: 15px; background: var(--bg); padding: 14px 16px; scroll-margin-top: 100px; }
.answer h3 { color: var(--strong); margin-bottom: 8px; font-size: 16px; }
.answer ul { list-style: none; margin: 0; padding: 0; }
.answer li { display: flex; gap: 3px 13px; align-items: baseline; flex-wrap: wrap; padding: 8px 0; font-size: 14px; }
.answer li + li { border-top: 1px solid var(--line); }
.answer strong { font-size: 16px; }
.answer span { margin-left: auto; }
@media (max-width: 460px) {
  .inputs { grid-template-columns: minmax(0, 1fr); }
  .answer time { width: 100%; }
  .buttons .btn { padding-inline: 11px; }
}
</style>
