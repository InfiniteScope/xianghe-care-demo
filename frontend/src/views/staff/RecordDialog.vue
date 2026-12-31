<script setup lang="ts">
import { computed, ref } from 'vue'
import { Clock3, History, PencilLine, MessageSquarePlus } from 'lucide-vue-next'
import type { Me, Stay, Care, Change } from '../../types'
import { api, RequestError, toast } from '../../api'
import Modal from '../../components/Modal.vue'
import categories from './categories'
import { chinaTime, numberOf, stamp, stayCode, useSave, messageOf } from './common'

const props = defineProps<{ me: Me; stays: Stay[]; person?: Stay; record?: Care }>()
const emit = defineEmits<{ close: []; saved: []; refresh: []; reported: [id: number] }>()
const reporting = ref(false)
const reported = ref(false)
const stale = ref(false)
const issue = ref('')
const { saving, error, submit } = useSave(() => {
  if (reporting.value && props.record) {
    reporting.value = false
    reported.value = true
    emit('reported', props.record.id)
  } else {
    emit('saved')
  }
}, e => {
  stale.value = e instanceof RequestError && [403, 404, 409].includes(e.status)
})
const editing = ref(!props.record)
const stayId = ref(props.record?.stayId ?? props.person?.id ?? 0)
const stay = computed(() => props.stays.find(s => s.id === stayId.value))
const supervisor = computed(() => props.me.role === 'admin' && props.me.supervisor)
const review = computed(() => supervisor.value && props.record?.pending && props.record.canReview)
const mayReport = computed(() => supervisor.value && props.record?.canReport && !props.record.pending && !reported.value)
const mayCorrect = computed(() => {
  if (!stay.value || !props.record) return false
  // 主管权限由服务端按原院、异议及原作者在岗状态判定，退住后仍可复核。
  if (review.value) return true
  return props.me.role === 'care' && !stay.value.dischargedAt
    && props.record.authorId === props.me.id && stay.value.nurseId === props.me.id
})
const original = props.record?.happenedAt ?? chinaTime()
// 一次打开登记表只有一个请求号。连接中断后由经办人核对，禁止自动重放。
const requestId = props.record ? undefined : crypto.randomUUID?.()
const receipt = ref<'draft' | 'unknown' | 'missing' | 'saved'>('draft')
function close() {
  if (saving.value) return
  if (receipt.value === 'saved') emit('saved')
  else emit('close')
}
async function verifyReceipt() {
  if (saving.value || !requestId) return
  saving.value = true
  error.value = ''
  try {
    const result = await api<{saved: boolean; recordId?: number}>('/records/receipt?stayId=' + stayId.value + '&requestId=' + requestId)
    if (result?.saved !== true && result?.saved !== false) throw new Error('回执不完整，请再次核对。')
    receipt.value = result.saved ? 'saved' : 'missing'
  } catch (e) {
    receipt.value = 'unknown'
    error.value = messageOf(e)
  } finally {
    saving.value = false
  }
}
async function register(fields: Record<string, unknown>, name: string) {
  saving.value = true
  error.value = ''
  try {
    const id = await api<number>('/records', { ...fields, stayId: stayId.value, requestId })
    if (!id) throw new Error('未收到登记编号')
    toast('已为' + name + '记录' + kind.value)
    emit('saved')
  } catch (e) {
    if (e instanceof RequestError && [400,401,403,404,409].includes(e.status)) {
      receipt.value = 'draft'
      error.value = messageOf(e)
    } else {
      receipt.value = 'unknown'
    }
  } finally {
    saving.value = false
  }
}
const date = ref(original.slice(0, 10))
const time = ref(original.slice(11, 16))
const kind = ref(props.record?.kind ?? '')
const summary = ref(props.record?.summary ?? '')
const internalNote = ref(props.record?.internalNote ?? '')
const reason = ref('')
const history = ref<Change[]>()
const fetching = ref(false)
const historyError = ref('')

// 更正历史由新到旧。最新快照对应的改后内容即当前记录，其余逐项对照相邻快照。
const versions = computed(() => history.value?.map((before, index, all) => ({
  before, after: index === 0 ? props.record : all[index - 1],
})))

function report() {
  if (!props.record || !mayReport.value || stale.value) return
  const reason = issue.value.trim()
  if (!reason || reason.length > 200) {
    error.value = '请填写 1 至 200 字的异议原因。'
    return
  }
  submit('/records/' + props.record.id + '/report', { reason }, '已登记异议，请核实后提交复核结论')
}

async function loadHistory() {
  if (!props.record || fetching.value) return
  historyError.value = ''
  fetching.value = true
  try {
    const changes = await api<Change[]>('/records/' + props.record.id + '/history')
    if (changes.length > props.record.revision) {
      historyError.value = '这条护理记录已更新，请关闭详情并刷新后再核对。'
      return
    }
    history.value = changes
  } catch (e) {
    historyError.value = messageOf(e)
  } finally {
    fetching.value = false
  }
}

function save() {
  if (saving.value || stale.value || receipt.value === 'unknown' || receipt.value === 'saved') return
  const record = props.record
  const target = stay.value
  if (!target || (target.dischargedAt && !review.value)) return
  if (!kind.value || !summary.value.trim()) {
    error.value = '请选择护理项目，并填写照护摘要。'
    return
  }
  // 选择器只显示到分，未改时间时保留原始秒数，避免更正摘要时改变时间。
  const minute = date.value + 'T' + time.value.slice(0, 5)
  const happenedAt = minute === original.slice(0, 16) ? original.slice(0, 19)
    : minute === target.admittedAt.slice(0, 16) ? target.admittedAt.slice(0, 19) : minute + ':00'
  if (happenedAt > chinaTime()) {
    error.value = '实际护理时间不能晚于现在，请核对日期和时间。'
    return
  }
  if (happenedAt < target.admittedAt.slice(0, 19)) {
    error.value = '实际护理时间不能早于本次入住，请核对入住单。'
    return
  }
  if (target.movedOutOn && date.value > target.movedOutOn && happenedAt !== original.slice(0, 19)) {
    error.value = '实际护理日期不能晚于搬离日 ' + target.movedOutOn + '。'
    return
  }
  if (target.dischargedAt && happenedAt > target.dischargedAt.slice(0, 19) && happenedAt !== original.slice(0, 19)) {
    error.value = '实际护理时间不能晚于本次退住的办结时间。'
    return
  }
  const fields = { happenedAt, kind: kind.value, summary: summary.value.trim(), internalNote: internalNote.value.trim() }
  if (record) {
    if (!mayCorrect.value) {
      error.value = '当前分工或入住状态已变化，请刷新后重新核对。'
      return
    }
    if (!reason.value.trim()) {
      error.value = review.value ? '请填写复核原因和结论。' : '请填写核对结果或更正原因。'
      return
    }
    submit('/records/' + record.id + '/correct',
      { ...fields, reason: reason.value.trim(), revision: record.revision, expectedPending: record.pending },
      review.value ? '院方复核已保存，原记录已留存' : '核对已保存，原记录已留存')
  } else {
    if (!requestId) {
      error.value = '无法生成登记编号，请使用 HTTPS 或本机地址打开系统。'
      return
    }
    void register(fields, target.name)
  }
}
</script>

<template>
  <Modal :title="!record ? '新增护理记录' : reporting ? '登记异议' : !editing ? '护理详情' : review ? '院方复核' : '核对与更正'" @close="close">
    <div v-if="record && !editing" class="stack detail">
      <div class="identity-box">
        <h3>{{ record.name }} · {{ record.kind }}</h3>
        <p class="muted">{{ numberOf(record.personId) }} · 入住单 {{ stayCode(record.stayId) }} · {{ record.bed }} 床</p>
        <p v-if="stay?.dischargedAt" class="secondary">已退住<span v-if="stay.movedOutOn"> · {{ stay.movedOutOn }} 搬离</span> · {{ stamp(stay.dischargedAt) }} 办结</p>
        <p class="row"><Clock3 :size="17"/>实际护理时间 {{ stamp(record.happenedAt) }}</p>
      </div>
      <p v-if="record.pending" class="pending">{{ review || (me.role === 'care' && !mayCorrect) ? '待本院护理主管复核' : '待核对' }}<span v-if="record.issue"> · {{ record.issue }}</span></p>
      <section><h4>照护摘要</h4><p>{{ record.summary }}</p></section>
      <section v-if="record.internalNote"><h4>内部备注 · 院内可见</h4><p>{{ record.internalNote }}</p></section>
      <p class="muted">{{ record.author }} 于 {{ stamp(record.recordedAt) }} 录入</p>
      <form v-if="reporting" class="stack report" @submit.prevent="report">
        <label class="field">异议原因
          <textarea v-model="issue" required maxlength="200" rows="3" :disabled="stale" placeholder="记录长者反映的问题及需要核实的内容" @input="error = ''"></textarea>
        </label>
        <p class="secondary">请核对入住单和原录入人。登记后可继续复核。</p>
        <p v-if="error" role="alert" class="error">{{ error }}</p>
        <button v-if="stale" class="btn" type="button" @click="emit('refresh')">关闭并刷新列表</button>
        <div v-else class="row">
          <button class="btn outline" type="button" :disabled="saving" @click="reporting = false; error = ''">取消</button>
          <button class="btn" type="submit" :disabled="saving">{{ saving ? '登记中…' : '确认登记' }}</button>
        </div>
      </form>
      <p v-else-if="reported" role="status" class="muted">异议已登记，正在刷新复核状态…</p>
      <button v-else-if="mayReport" class="btn" @click="reporting = true">
        <MessageSquarePlus :size="18"/>登记异议
      </button>
      <button v-if="mayCorrect" class="btn" @click="editing = true">
        <PencilLine :size="18"/>{{ review ? '院方复核' : record.pending ? '核对更正' : '更正记录' }}
      </button>
      <p v-else-if="record.pending && me.role === 'care'" class="muted">此记录由交接前的护理员录入，请联系本院护理主管复核。</p>
      <p v-else-if="record.pending" class="muted">在住期间由当前负责的原录入人核对。长者已退住、原录入人已换岗、账号停用或重置后尚未激活时，请交本院护理主管复核。</p>
      <button v-if="history === undefined" class="link" :disabled="fetching" @click="loadHistory">
        <History :size="17"/>{{ fetching ? '正在读取' : '查看更正历史' }}
      </button>
      <p role="alert" class="error" v-if="historyError">{{ historyError }}</p>
      <section v-if="history">
        <h4>更正历史</h4>
        <p v-if="!history.length" class="muted">这条记录暂无更正。</p>
        <article v-for="({ before, after }, i) in versions" :key="i">
          <strong>核对人　{{ before.by }} · {{ stamp(before.changedAt) }}</strong>
          <p class="pending" v-if="before.issue">原异议　{{ before.issue }}</p>
          <p>原因与结论　{{ before.reason }}</p>
          <p class="muted">原记录　{{ stamp(before.happenedAt) }} · {{ before.kind }}</p>
          <p>{{ before.summary }}</p>
          <p class="muted" v-if="before.internalNote">原内部备注　{{ before.internalNote }}</p>
          <template v-if="after">
            <p class="muted">核对后　{{ stamp(after.happenedAt) }} · {{ after.kind }}</p>
            <p>{{ after.summary }}</p>
            <p class="muted" v-if="after.internalNote">核对后内部备注　{{ after.internalNote }}</p>
          </template>
        </article>
      </section>
    </div>

    <form v-else class="stack" @submit.prevent="save" @input="error = ''">
      <fieldset class="stack" :disabled="saving || stale || receipt !== 'draft'">
      <section v-if="review && record" class="identity-box">
        <h4>原录入人　{{ record.author }}　·　复核人　{{ me.name }}</h4>
        <p v-if="record.issue" class="pending">异议内容　{{ record.issue }}</p>
        <p v-if="stay?.dischargedAt" class="secondary">本次入住已办结<span v-if="stay.movedOutOn"> · {{ stay.movedOutOn }} 搬离</span></p>
        <p class="secondary">核对无误可保留原内容，填写复核依据与结论后提交。系统保留前后版本。</p>
      </section>
      <p v-else-if="record?.pending" class="pending">{{ record.issue || '待核对' }}。请填写核实结果，保存后将办结这条申请。</p>
      <label class="field">长者
        <select v-model.number="stayId" required :disabled="!!record || !!person">
          <option disabled :value="0">请先选择长者</option>
          <option v-for="p in stays" :key="p.id" :value="p.id">{{ p.name }} · 入住单 {{ stayCode(p.id) }} · {{ numberOf(p.personId) }} · {{ p.bed }} 床</option>
        </select>
      </label>
      <div class="time-fields">
        <label class="field">护理日期
          <input v-model="date" type="date" :min="stay?.admittedAt.slice(0, 10)" :max="chinaTime().slice(0, 10)" required
            @invalid="error = '请输入从本次入住日到今天之间的实际护理日期。'">
        </label>
        <label class="field">实际时间<input v-model="time" type="time" required></label>
      </div>
      <fieldset>
        <legend>护理项目</legend>
        <div class="choices">
          <button v-if="record && !categories.some(c => c.name === record?.kind)" type="button"
            :aria-pressed="kind === record.kind" @click="kind = record.kind">{{ record.kind }}</button>
          <button v-for="cat in categories" :key="cat.name" type="button" :aria-pressed="kind === cat.name" @click="kind = cat.name; error = ''">
            <component :is="cat.icon" :size="18"/>{{ cat.name }}
          </button>
        </div>
      </fieldset>
      <label class="field">照护摘要
        <small class="muted">长者及获授权家属可见</small>
        <textarea v-model="summary" maxlength="500" rows="2" placeholder="简要描述完成的服务" required></textarea>
      </label>
      <label class="field">内部备注（选填）
        <input v-model="internalNote" maxlength="500" placeholder="仅院内授权人员可见">
      </label>
      <label class="field" v-if="record">{{ review ? '复核原因与结论' : '更正原因' }}
        <input v-model="reason" maxlength="200" required :placeholder="review ? '请说明核对依据和结果' : '填写核对结果，更正前的内容将保留'">
      </label>
      </fieldset>
      <template v-if="receipt === 'unknown'">
        <p role="alert" class="error">{{ error || '暂未收到登记结果。请保留此表单，联网后先核对本次登记。' }}</p>
        <button class="btn" type="button" :disabled="saving" @click="verifyReceipt">{{ saving ? '正在核对…' : '核对本次登记' }}</button>
      </template>
      <template v-else-if="receipt === 'saved'">
        <p role="status" class="identity-box">已确认本次护理记录已保存，无需重复提交。</p>
        <button class="btn" type="button" @click="close">关闭并刷新列表</button>
      </template>
      <template v-else>
      <p v-if="receipt === 'missing'" role="status">暂未查到本次登记，可使用原编号重试。</p>
      <p v-if="error" role="alert" class="error">{{ error }}</p>
      <button v-if="stale" class="btn" type="button" @click="emit('refresh')">关闭并刷新列表</button>
      <button v-else class="btn" type="submit" :disabled="saving || !stay">
        {{ saving ? '正在保存…' : receipt === 'missing' ? '使用原编号重试' : review ? '提交复核' : record ? '保存更正' : '保存护理记录' }}
      </button>
      </template>
    </form>
  </Modal>
</template>

<style scoped>
.identity-box{padding:16px;background:var(--soft);border-radius:16px}
.identity-box .row{margin-top:10px;font-size:14px}
h4{margin:0 0 5px;font-size:15px}
.detail{overflow-wrap:anywhere}
section p{white-space:pre-wrap}
fieldset,legend{border:0;margin:0;padding:0;min-width:0}
article{margin-top:12px;padding:14px;border-left:3px solid #9ac4b4;background:#f5f8f6;font-size:14px}
article p{margin-top:4px}
.pending{color:#97521a}
.report{padding:16px;background:#f7f8f4;border:1px solid var(--line);border-radius:16px}
.report .row{justify-content:flex-end;flex-wrap:wrap}
@media(prefers-reduced-motion:no-preference){
  .report,article{animation:reveal .23s cubic-bezier(.2,.7,.2,1)}
  .choices button{transition:background .16s,border-color .16s,color .16s}
  @keyframes reveal{from{opacity:0;transform:translateY(4px)}}
}
.time-fields,.choices{display:grid;grid-template-columns:1.2fr 1fr;gap:8px}
.choices{grid-template-columns:repeat(2,minmax(0,1fr));margin-top:8px}
.time-fields .field{min-width:0}
.choices button{border:1px solid var(--line);border-radius:12px;min-height:42px;display:flex;justify-content:center;align-items:center;gap:7px;font-size:15px}
.choices button:hover,.choices button[aria-pressed=true]{background:var(--soft);border-color:var(--g);color:var(--g)}
.choices button[aria-pressed=true]{font-weight:600}
@media(max-width:385px){.time-fields{grid-template-columns:1fr}}
@media(min-width:460px){.choices{grid-template-columns:repeat(4,minmax(0,1fr))}.choices button{flex-direction:column;font-size:14px;min-height:60px}}
</style>
