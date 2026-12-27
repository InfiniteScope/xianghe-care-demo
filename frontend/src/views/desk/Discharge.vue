<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import { CalendarCheck, CircleAlert, ClipboardCheck, Plus, Trash2 } from 'lucide-vue-next'
import type { Stay } from '../../types'
import { today } from './people'
import { differenceIssue, type DifferenceDraft, type Discharge } from './settlement'

const props = defineProps<{ stay: Stay; busy: boolean }>()
const emit = defineEmits<{ submit: [form: Discharge]; cancel: [] }>()
const movedOutOn = ref(today())
const movedOut = ref(false)
const handedOver = ref(false)
const checked = ref(false)
const hasDifferences = ref(false)
const rows = ref<DifferenceDraft[]>([])
const list = ref<HTMLDivElement>()
let key = 0
async function add() {
  if (rows.value.length >= 50) return
  rows.value.push({ key: ++key, item: '', amount: '', transferred: false })
  await nextTick()
  list.value?.querySelector<HTMLElement>('section:last-of-type input')?.focus()
}
function choose(value: boolean) {
  hasDifferences.value = value
  if (value && !rows.value.length) void add()
}
const issue = computed(() => {
  if (!movedOutOn.value || movedOutOn.value < props.stay.admittedAt.slice(0,10) || movedOutOn.value > today()) {
    return '搬离日应在入住日与今天之间。'
  }
  if (!movedOut.value) return '须实际搬离后才能办理退住。'
  if (!handedOver.value) return '请核实已完成退住交接。'
  if (!checked.value) return '请先核对账目。'
  return hasDifferences.value ? differenceIssue(rows.value) : ''
})

function submit() {
  if (props.busy || issue.value) return
  emit('submit', {
    movedOutOn: movedOutOn.value, movedOut: movedOut.value, handedOver: handedOver.value,
    checked: checked.value, hasDifferences: hasDifferences.value,
    differences: hasDifferences.value ? rows.value.map(line => ({
      item: line.item.trim(), amount: Number(line.amount), transferred: line.transferred
    })) : []
  })
}
</script>

<template>
  <form class="stack checkout" novalidate @submit.prevent="submit">
    <div class="split date">
      <label class="row" for="moved-date"><CalendarCheck :size="18"/>实际搬离日</label>
      <input id="moved-date" v-model="movedOutOn" type="date" :min="stay.admittedAt.slice(0, 10)" :max="today()" required :disabled="busy">
    </div>
    <div class="checks">
      <label><input v-model="movedOut" type="checkbox" :disabled="busy">已实际搬离</label>
      <label><input v-model="handedOver" type="checkbox" :disabled="busy">已完成交接</label>
      <label><input v-model="checked" type="checkbox" :disabled="busy">已核对账目</label>
    </div>
    <div class="split settle">
      <h3 class="row"><ClipboardCheck :size="18"/>对账结果</h3>
      <div class="choices" role="group" aria-label="是否有差异">
        <button v-for="flag in [false, true]" :key="String(flag)" type="button" :aria-pressed="hasDifferences === flag"
          :disabled="busy" @click="choose(flag)">{{ flag ? '有差异' : '无差异' }}</button>
      </div>
    </div>
    <div v-if="hasDifferences" ref="list" class="stack entries">
      <p class="muted">按实际正负差额逐笔登记，交财务后即可办理，无需等待结清。</p>
      <section v-for="(line, i) in rows" :key="line.key">
        <div class="split">
          <strong>第 {{ i + 1 }} 笔</strong>
          <button v-if="rows.length > 1" type="button" :aria-label="'删除差异 ' + (i + 1)" :disabled="busy" @click="rows.splice(i, 1)">
            <Trash2 :size="16" />删除
          </button>
        </div>
        <div class="entry">
          <label class="field">差异事项
            <input v-model.trim="line.item" :aria-label="'差异事项 ' + (i+1)" placeholder="如床位费" maxlength="80" required :disabled="busy">
          </label>
          <label class="field">差额（元）
            <input v-model.trim="line.amount" :aria-label="'差额 ' + (i+1)" placeholder="如 -20.00" maxlength="12" required :disabled="busy">
          </label>
        </div>
        <label class="row transfer">
          <input v-model="line.transferred" :aria-label="'已移交财务 ' + (i+1)" type="checkbox" :disabled="busy">
          已移交财务
        </label>
      </section>
      <button type="button" class="btn outline" :disabled="busy || rows.length >= 50" @click="add">
        <Plus :size="17"/>添加差异
      </button>
    </div>
    <div class="hint" role="status" :class="{ ready: !issue }">
      <CircleAlert :size="17"/>
      {{ issue || ('办结后立即释放 ' + stay.bed + ' 床，终止本次共享，保留历史。') }}
    </div>
    <div class="row buttons">
      <button type="button" class="btn outline" :disabled="busy" @click="emit('cancel')">取消</button>
      <button type="submit" class="btn danger" :disabled="!!issue || busy">{{ busy ? '正在办结…' : '确认退住' }}</button>
    </div>
  </form>
</template>

<style scoped>
.checkout { gap: 13px; }
.checkout .split { flex-wrap: wrap; }
.date label, .settle h3 { font-size: 16px; font-weight: 600; color: var(--strong); }
.checkout .date input[type=date] { flex: 1 1 150px; width: auto; max-width: 100%; }
.checks { display: flex; flex-wrap: wrap; gap: 0 14px; padding: 8px 0; border-block: 1px solid var(--line); }
.checks label, .transfer { display: flex; gap: 6px; align-items: center; min-height: 42px; font-weight: 550; font-size: 15px; cursor: pointer; }
.checkout input[type=checkbox] { margin: 0; }
.choices { border-radius: 12px; padding: 3px; display: inline-flex; background: var(--bg); }
.choices button { border-radius: 10px; padding: 8px 15px; min-height: 40px; color: var(--sub); transition: background .18s, color .18s; }
.choices button[aria-pressed=true] { background: var(--g); color: white; }
.entries { gap: 10px; }
.entries p, .entry, .hint { font-size: 14px; }
.entries section { background: var(--bg); border: 1px solid var(--line); padding: 10px 15px 6px; border-radius: 15px; }
.entries strong { font-size: 15px; color: var(--strong); }
.entries .split button { display: flex; align-items: center; gap: 5px; color: #913d28; font-size: 14px; padding: 6px 0; }
.entry { display: grid; grid-template-columns: minmax(0,1fr) minmax(0,1fr); gap: 8px; margin-top: 6px; }
.entry input { font-size: 16px; scroll-margin-block: 100px; }
.hint { display: flex; align-items: start; gap: 8px; background: #fff4df; color: #774b12; padding: 10px 13px; border-radius: 12px; }
.hint svg { margin-top: 2px; }
.hint.ready { background: var(--soft); color: var(--strong); }
.buttons { justify-content: end; }
@media(max-width: 390px) {
  .entry { grid-template-columns: minmax(0,1fr); }
  .checks label { flex: 1 0 118px; }
  .choices button { padding-inline: 10px; }
}
</style>
