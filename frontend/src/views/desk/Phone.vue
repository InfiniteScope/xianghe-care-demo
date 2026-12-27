<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { PhoneCall } from 'lucide-vue-next'
import type { Stay } from '../../types'
import { phonePattern } from './people'

const props = defineProps<{ stay: Stay; busy: boolean }>()
const emit = defineEmits<{ submit: [form: { phone: string; identityChecked: boolean; residentConfirmed: boolean; numberVerified: boolean }]
  cancel: [] }>()
const phone = ref('')
const identityChecked = ref(false)
const residentConfirmed = ref(false)
const numberVerified = ref(false)
const validNumber = computed(() => phonePattern.test(phone.value) && phone.value !== props.stay.contactPhone)
const ready = computed(() => validNumber.value && identityChecked.value && residentConfirmed.value && numberVerified.value)
watch(phone, () => { numberVerified.value = false })
function submit() {
  if (!props.busy && ready.value) emit('submit', {
    phone: phone.value, identityChecked: identityChecked.value, residentConfirmed: residentConfirmed.value,
    numberVerified: numberVerified.value
  })
}
</script>

<template>
  <form class="stack" novalidate autocomplete="off" @submit.prevent="submit">
    <div class="notice">
      <strong class="row"><PhoneCall :size="17"/>{{ stay.contactName }} · {{ stay.contactPhone }}</strong>
      <p>请在原院当面办理，禁止仅凭来电换号。</p>
    </div>
    <label class="field">新号码
      <input v-model.trim="phone" type="tel" inputmode="numeric" maxlength="15" placeholder="请输入 6 至 15 位模拟数字" required :disabled="busy">
    </label>
    <p v-if="phone && !validNumber" class="error" role="alert">请填写与原号码不同的 6 至 15 位模拟号码。</p>
    <div class="checks">
      <label class="row"><input v-model="identityChecked" :disabled="busy" type="checkbox">已核实到场家属证件</label>
      <label class="row"><input v-model="residentConfirmed" :disabled="busy" type="checkbox">已与长者当面确认</label>
      <label class="row"><input v-model="numberVerified" :disabled="busy || !validNumber" type="checkbox">已拨通新号并确认本人使用</label>
    </div>
    <div class="row buttons">
      <button type="button" class="btn outline" :disabled="busy" @click="emit('cancel')">取消</button>
      <button type="submit" class="btn" :disabled="!ready || busy">{{ busy ? '正在换号…' : '确认换号' }}</button>
    </div>
  </form>
</template>

<style scoped>
.notice { padding: 13px 15px; border-radius: 15px; background: var(--soft); color: var(--strong); }
.notice p { font-size: 14px; margin-top: 5px; }
.checks label { cursor: pointer; min-height: 44px; }
.checks input { margin: 0; }
.buttons { justify-content: end; }
</style>
