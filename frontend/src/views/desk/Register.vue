<script setup lang="ts">
import { computed, nextTick, reactive, ref } from 'vue'
import { BedSingle, ContactRound, IdCard, RefreshCw } from 'lucide-vue-next'
import { api, RequestError, toast } from '../../api'
import Modal from '../../components/Modal.vue'
import type { Bed, Staff, Stay } from '../../types'
import { codeOf, documentPattern, phonePattern, stayCode, today } from './people'

const props = defineProps<{
  beds: Bed[]; nurses: Staff[]; people: Stay[]; visits: Stay[]; initial: { bedId?: number; person?: Stay }
  loading: boolean; loadError: string
}>()
const emit = defineEmits<{ close: [bedId?: number, stayId?: number]; refresh: [] }>()
const busy = ref(false)
const error = ref('')
const alert = ref<HTMLElement>()
const bedId = ref(props.initial.bedId ?? 0)
const bed = computed(() => props.beds.find(b => b.id === bedId.value))
const room = ref(bed.value?.room ?? '')
const roomNumbers = computed(() => Array.from(new Set(props.beds.map(b => b.room))))
const choices = computed(() => props.beds.filter(b => b.state === 'FREE' || b.id === bedId.value)
  .sort((a, b) => Number(b.room === room.value) - Number(a.room === room.value)))
const alternatives = computed(() => choices.value.filter(b => b.state === 'FREE')
  .sort((a, b) => Number(b.floor === bed.value?.floor) - Number(a.floor === bed.value?.floor))
  .slice(0, 3))
const nurseId = ref(props.nurses[0]?.id ?? 0)
const admittedOn = ref(today())
const former = computed(() => props.people.filter(s => s.dischargedAt))
const personId = ref(props.initial.person?.personId ?? 0)
const blank = { name: '', documentNo: '', age: '' as number | '', gender: '女',
  level: '自理', contactName: '', contactPhone: '' }
const form = reactive({ ...blank })
// 档案列表只保留每人的最近一次入住，床位日期必须从全部入住单取。
const exitDays = computed(() => {
  const byBed = new Map<number, string>()
  const byDocument = new Map<string, string>()
  for (const visit of props.visits) {
    if (!visit.dischargedAt) continue
    const day = visit.dischargedAt.slice(0, 10)
    const documentNo = visit.documentNo?.toUpperCase()
    if (day > (byBed.get(visit.bedId) ?? '')) byBed.set(visit.bedId, day)
    if (documentNo && day > (byDocument.get(documentNo) ?? '')) byDocument.set(documentNo, day)
  }
  return { byBed, byDocument }
})
const earliestDay = computed(() => {
  const bedDay = exitDays.value.byBed.get(bedId.value) ?? ''
  const personDay = exitDays.value.byDocument.get(form.documentNo.toUpperCase()) ?? ''
  return bedDay > personDay ? bedDay : personDay
})
const matches = computed(() => personId.value ? [] : props.people.filter(p =>
  p.name === form.name || p.documentNo?.toUpperCase() === form.documentNo.toUpperCase()))
let draft = { ...blank }

function choosePerson(id: number) {
  const person = former.value.find(s => s.personId === id)
  if (!personId.value) draft = { ...form }
  personId.value = person?.personId ?? 0
  if (person) {
    const { name, documentNo, age, gender, level, contactName, contactPhone } = person
    Object.assign(form, { name, documentNo: documentNo ?? '', age, gender, level,
      contactName: contactName ?? '', contactPhone: contactPhone ?? '' })
  } else {
    Object.assign(form, draft)
  }
  error.value = ''
}
if (personId.value) choosePerson(personId.value)

function pickBed() {
  if (bed.value) room.value = bed.value.room
  error.value = ''
}

function missing() {
  if (!room.value) return '请选择房间。'
  if (!bed.value || bed.value.room !== room.value) return '请选择床位。'
  if (bed.value.state === 'OCCUPIED') return '这张床已有人入住，请改选空床。'
  if (!admittedOn.value || admittedOn.value > today()) return '请选择今天或之前的入住日期。'
  if (admittedOn.value < earliestDay.value) return '请核对床位和长者的退住记录，入住日不能早于 ' + earliestDay.value + '。'
  if (!props.nurses.some(n => n.id === nurseId.value)) return '请选择在岗责任护理员。'
  if (!form.name) return '请填写长者姓名。'
  if (!documentPattern.test(form.documentNo)) return '请输入模拟证件号，SIM- 后接 1 至 24 位英文字母、数字或短横线。'
  if (!Number.isInteger(form.age) || Number(form.age) < 1 || Number(form.age) > 120) return '请填写 1 至 120 之间的整数年龄。'
  if (!form.gender) return '请选择性别。'
  if (!form.level) return '请选择护理级别。'
  if (!form.contactName) return '请填写家属姓名。'
  if (!phonePattern.test(form.contactPhone)) return '请填写家属电话，仅用 6 至 15 位模拟数字。'
  if (personId.value && !former.value.some(s => s.personId === personId.value)) return '原档案已有在住记录，请先核实。'
  return ''
}

async function admit() {
  if (busy.value || props.loading || props.loadError) return
  error.value = missing()
  if (error.value) {
    await nextTick()
    alert.value?.focus()
    return
  }
  busy.value = true
  try {
    const id = await api<number>('/stays', {
      ...form, personId: personId.value || undefined, bedId: bedId.value,
      nurseId: nurseId.value, admittedOn: admittedOn.value
    })
    toast(form.name + ' 已入住 ' + bed.value?.label + ' 床 · ' + stayCode(id))
    emit('close', bedId.value, id)
  } catch (e) {
    // Keep the complete draft separate from refreshed room and admission data.
    error.value = (e as Error).message
    if (e instanceof RequestError && e.status === 409) error.value += '。已保留填写资料，请核对后再试。'
    emit('refresh')
  } finally {
    busy.value = false
    await nextTick()
    if (error.value) alert.value?.focus()
  }
}
</script>

<template>
  <Modal title="办理入住" @close="!busy && emit('close')">
    <form class="registration" novalidate autocomplete="off" @submit.prevent="admit">
      <section>
        <div class="split">
          <h3><BedSingle :size="18" />床位与照护</h3>
          <button class="link" type="button" :disabled="busy || loading" @click="emit('refresh')">
            <RefreshCw :size="14"/>刷新床位
          </button>
        </div>
        <p v-if="loadError" class="error" role="alert">{{ loadError }}</p>
        <p v-if="error" ref="alert" tabindex="-1" class="error" role="alert">{{ error }}</p>
        <div class="fields">
          <label class="field">选择房间
            <select v-model="room" required :disabled="busy" aria-label="选择房间" @change="bedId = 0; error = ''">
              <option value="">请选择房间</option>
              <option v-for="num in roomNumbers" :key="num" :value="num">{{ num }} 室</option>
            </select>
          </label>
          <label class="field" for="reg-bed">选择床位
            <select id="reg-bed" v-model.number="bedId" required :disabled="busy" aria-label="选择床位" @change="pickBed">
              <option :value="0">请选择空床</option>
              <option v-for="b in choices" :key="b.id" :value="b.id" :disabled="b.state === 'OCCUPIED'">
                {{ b.label }} 床 · {{ b.state === 'FREE' ? '空床' : '已入住' }}
              </option>
            </select>
          </label>
          <div v-if="bed?.state === 'OCCUPIED'" class="conflict full">
            <strong>{{ bed.label }} 床已入住。{{ alternatives.length ? '请改选空床。' : '暂无其他空床，请稍后刷新。' }}</strong>
            <button v-for="choice in alternatives" :key="choice.id" type="button" class="link" :disabled="busy"
              @click="bedId = choice.id; pickBed()">改选 {{ choice.label }} 床</button>
          </div>
          <p v-else-if="!choices.length" class="error full">暂无空床，可稍后刷新本单。</p>
          <p v-else class="hint full">填单时不占床，先办成者入住。改选空床会同步房号。</p>
          <label class="field">入住日期
            <input v-model="admittedOn" type="date" :min="earliestDay || undefined" :max="today()" :disabled="busy"
              :aria-describedby="earliestDay ? 'admission-limit' : undefined" required>
          </label>
          <label class="field">责任护理员
            <select v-model.number="nurseId" required :disabled="busy || !nurses.length" aria-label="责任护理员">
              <option v-if="!nurses.some(n => n.id === nurseId)" :value="nurseId" disabled>请重新选择</option>
              <option v-for="n in nurses" :key="n.id" :value="n.id">{{ n.name }}</option>
            </select>
          </label>
          <p v-if="earliestDay" id="admission-limit" class="hint full">
            根据床位和长者的退住记录，最早可选 {{ earliestDay }}。办结当天可入住。
          </p>
          <p v-if="!nurses.length" class="error full">暂无在岗护理员，请联系院方管理员。</p>
        </div>
      </section>
      <section>
        <h3><IdCard :size="18"/>长者档案</h3>
        <div class="fields">
          <select v-if="former.length || personId" class="full" aria-label="选择长者档案" :disabled="busy"
            :value="personId" @change="choosePerson(Number(($event.target as HTMLSelectElement).value))">
            <option :value="0">新建长者档案</option>
            <option v-for="s in former" :key="s.personId" :value="s.personId">
              再次入住 · {{ s.name }} · {{ codeOf(s.personId) }} · {{ s.documentNo }}
            </option>
          </select>
          <p v-if="personId" class="hint full">沿用原姓名、性别和证件号。请核对本次家属电话及授权。</p>
          <label class="field">长者姓名
            <input v-model.trim="form.name" :readonly="!!personId" required maxlength="40" placeholder="请输入模拟姓名" :disabled="busy">
          </label>
          <label class="field">模拟证件号
            <input v-model.trim="form.documentNo" :readonly="!!personId" required maxlength="28" placeholder="SIM-A001" :disabled="busy">
          </label>
          <div v-if="matches.length" class="matches full">
            <strong>发现同名或同证件档案，请核对</strong>
            <div v-for="s in matches" :key="s.personId" class="split">
              <span>{{ s.name }} · {{ s.documentNo }}</span>
              <button v-if="s.dischargedAt" type="button" class="link" :disabled="busy" @click="choosePerson(s.personId)">沿用档案</button>
              <span v-else>{{ s.bed }} 床在住</span>
            </div>
          </div>
          <div class="profile full">
            <label class="field">年龄
              <input v-model.number="form.age" type="number" inputmode="numeric" min="1" max="120" required placeholder="周岁" :disabled="busy">
            </label>
            <label class="field">性别
              <select v-model="form.gender" aria-label="性别" :disabled="busy || !!personId" required><option>女</option><option>男</option></select>
            </label>
            <label class="field">护理级别
              <select v-model="form.level" aria-label="护理级别" :disabled="busy" required>
                <option value="">请选择</option><option>自理</option><option>半自理</option><option>失能</option>
              </select>
            </label>
          </div>
        </div>
      </section>
      <section>
        <h3><ContactRound :size="18"/>登记回拨联系人</h3>
        <div class="fields">
          <label class="field">家属姓名
            <input v-model.trim="form.contactName" :disabled="busy" required maxlength="40" placeholder="模拟家属姓名">
          </label>
          <label class="field">家属电话
            <input v-model.trim="form.contactPhone" type="tel" inputmode="numeric" :disabled="busy"
              required maxlength="15" placeholder="00000000001">
          </label>
          <p class="hint full">仅用于回拨核验。自助查阅须在入住后另行授权。</p>
        </div>
      </section>
      <div class="row buttons">
        <small class="muted">仅填模拟资料</small>
        <button type="button" class="btn outline" :disabled="busy" @click="emit('close')">取消</button>
        <button type="submit" class="btn" :disabled="busy || loading || !!loadError">{{ busy ? '正在办理…' : '确认入住' }}</button>
      </div>
    </form>
  </Modal>
</template>

<style scoped>
.registration { display: grid; gap: 17px; grid-template-columns: minmax(0, 1fr); }
.registration section { display: grid; gap: 10px; grid-template-columns: minmax(0,1fr); }
.registration section + section { padding-top: 15px; border-top: 1px solid var(--line); }
.registration h3 { display: flex; gap: 7px; align-items: center; color: var(--strong); font-size: 16px; }
.registration .link { font-size: 14px; }
.fields, .profile { display: grid; gap: 10px 13px; grid-template-columns: repeat(2, minmax(0,1fr)); }
.profile { grid-template-columns: minmax(0,1fr) minmax(0,1fr) minmax(0,1.45fr); }
.registration .field { font-size: 14px; gap: 4px; }
.registration :is(select, input) { font-size: 16px; padding: 8px 10px; min-height: 42px; }
.registration input:read-only { color: var(--sub); background: var(--bg); }
.full { grid-column: 1 / -1; }
.hint { font-size: 13px; color: var(--sub); }
.error { scroll-margin-top: 100px; }
.conflict, .matches { font-size: 14px; border-radius: 12px; padding: 10px 12px; color: #784d12; background: #fff4de; }
.conflict { display: flex; flex-wrap: wrap; gap: 8px; }
.conflict strong { width: 100%; }
.conflict .link { min-height: 39px; border-radius: 10px; padding: 4px 10px; background: var(--paper); }
.matches .split { flex-wrap: wrap; margin-top: 6px; }
.buttons { justify-content: end; flex-wrap: wrap; }
.buttons small { margin-right: auto; }
@media(max-width: 450px) {
  .fields,.profile { gap: 10px 8px; }
  .registration :is(select, input) { padding-inline: 7px; }
}
@media(max-width: 365px) {
  .fields { grid-template-columns: minmax(0,1fr); }
  .buttons small { flex-basis: 100%; }
}
</style>
