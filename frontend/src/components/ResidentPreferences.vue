<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { BookHeart, CircleAlert, PencilLine } from 'lucide-vue-next'
import { api, RequestError, toast } from '../api'
import type { ResidentPreference } from '../types'
import Modal from './Modal.vue'

const props = defineProps<{ stayId:number; editable:boolean; extra?:boolean; meal?:boolean }>()
const fields = [
  { key:'favorites', label:'饮食喜好', hint:'喜欢清淡的饭菜，爱吃南瓜' },
  { key:'avoidances', label:'忌口和注意事项', hint:'不吃香菜，牛奶请单独放' },
  { key:'interests', label:'日常爱好', hint:'喜欢听戏、下棋，下午在院里散步' },
  { key:'habits', label:'照护习惯', hint:'早上习惯晚起，进门前请先敲门' }
] as const
type Draft = Pick<ResidentPreference, typeof fields[number]['key'] | 'revision'>
const saved = ref<ResidentPreference>()
const draft = ref<Draft>()
const loading = ref(false)
const saving = ref(false)
const error = ref('')
const warning = ref('')
const populated = computed(() => fields.filter(field => saved.value?.[field.key]))
const changed = computed(() => fields.some(field => draft.value?.[field.key].trim() !== saved.value?.[field.key]))
const clearing = computed(() => draft.value && !fields.some(field => draft.value?.[field.key].trim()))
const summary = computed(() => props.meal ? populated.value.filter(f => f.key === 'favorites' || f.key === 'avoidances') : populated.value)
const other = computed(() => populated.value.filter(f => f.key === 'interests' || f.key === 'habits'))
let generation = 0
let timer: number

function clear() {
  ++generation
  saved.value = draft.value = undefined
  loading.value = saving.value = false
  warning.value = error.value = ''
}

async function refresh() {
  if (draft.value || loading.value || document.hidden) return
  const current = ++generation
  loading.value = true
  try {
    const data = await api<ResidentPreference>('/preferences/' + props.stayId)
    if (current !== generation || data.stayId !== props.stayId) return
    saved.value = data
    error.value = ''
  } catch (e) {
    if (current !== generation) return
    saved.value = undefined
    error.value = (e as Error).message
  } finally {
    if (current === generation) loading.value = false
  }
}

function visibility() {
  // 护理员在别处接班或转派后，返回页面要先核实当前分工。
  if (document.hidden && !props.editable) clear()
  if (!document.hidden) void refresh()
}

watch(() => [props.stayId, props.editable], () => {
  clear()
  void refresh()
}, {immediate:true})
onMounted(() => {
  document.addEventListener('visibilitychange', visibility)
  timer = window.setInterval(refresh, 30000)
})
onBeforeUnmount(() => {
  clear()
  window.clearInterval(timer)
  document.removeEventListener('visibilitychange', visibility)
})
defineExpose({ refresh, saved, loading, editing:computed(() => !!draft.value) })

function edit() {
  if (!saved.value || !props.editable || loading.value) return
  const { favorites, avoidances, interests, habits, revision } = saved.value
  draft.value = { favorites, avoidances, interests, habits, revision }
  warning.value = ''
}

async function save() {
  if (!props.editable || !changed.value || !draft.value || saving.value) return
  const current = ++generation
  saving.value = true
  warning.value = ''
  try {
    const data = await api<ResidentPreference>('/preferences/' + props.stayId, draft.value)
    if (current !== generation || data.stayId !== props.stayId) return
    saved.value = data
    draft.value = undefined
    toast(populated.value.length ? '已保存喜好' : '已清空喜好')
  } catch (e) {
    if (current !== generation) return
    if (e instanceof RequestError && [0,403,404,409].includes(e.status)) {
      // 超时、冲突或转派后先读取实际结果，防止旧草稿覆盖新内容。
      clear()
      toast(e.message)
      await refresh()
    } else warning.value = (e as Error).message
  } finally {
    if (current === generation) saving.value = false
  }
}
</script>

<template>
  <section class="preferences card" :class="{extra,meal}" :aria-label="editable?'我的喜好':'长者喜好'">
    <div class="split actions">
      <h2 class="row"><BookHeart :size="24" aria-hidden="true"/>{{ editable ? '我的喜好' : '长者喜好' }}</h2>
      <button v-if="editable && saved" class="btn outline" :disabled="loading" aria-haspopup="dialog" @click="edit">
        <PencilLine :size="19" aria-hidden="true"/>{{ populated.length ? '修改喜好' : '填写喜好' }}
      </button>
      <button v-if="error" class="btn outline" :disabled="loading" @click="refresh">重新读取</button>
    </div>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
    <p v-else-if="!saved" role="status" class="muted">正在读取喜好…</p>
    <template v-else>
      <dl v-if="summary.length">
        <div v-for="field in summary" :key="field.key" :class="{notice:field.key==='avoidances'}">
          <dt class="row"><CircleAlert v-if="field.key==='avoidances'" :size="20" aria-hidden="true"/>{{ field.label }}</dt>
          <dd>{{ saved[field.key] }}</dd>
        </div>
      </dl>
      <p v-else class="muted">{{ editable ? '告诉护理员您爱吃什么、有哪些忌口，或写下生活习惯。' : '长者暂未填写饮食喜好，代订前请当面核对。' }}</p>
      <details v-if="meal && other.length">
        <summary>日常爱好与照护习惯</summary>
        <dl>
          <div v-for="field in other" :key="field.key">
            <dt>{{ field.label }}</dt>
            <dd>{{ saved[field.key] }}</dd>
          </div>
        </dl>
      </details>
    </template>
    <Modal v-if="editable && draft" title="我的喜好" @close="!saving && (draft=undefined)">
      <form class="editor stack" @submit.prevent="save">
        <p class="muted">您可以只写想说的内容。仅您和本次入住的责任护理员可见。清空某项后保存即可删除该项。</p>
        <label v-for="field in fields" :key="field.key" class="field">
          <span class="split">{{ field.label }}<small>{{ draft[field.key].length }} / 160</small></span>
          <textarea v-model="draft[field.key]" rows="2" maxlength="160" autocomplete="off" :aria-label="field.label"
            :placeholder="field.hint" :disabled="saving"/>
        </label>
        <p v-if="warning" role="alert" class="error">{{ warning }}</p>
        <p v-else-if="clearing && changed" role="status" class="muted">保存后将清空本次入住的全部喜好。</p>
        <div class="footer">
          <button type="button" class="btn outline" :disabled="saving" @click="draft=undefined">取消</button>
          <button class="btn" :disabled="!changed || saving">{{ saving ? '正在保存…' : '保存喜好' }}</button>
        </div>
      </form>
    </Modal>
  </section>
</template>

<style scoped>
.preferences{display:grid;gap:12px;grid-template-columns:minmax(0,1fr);overflow-wrap:anywhere;grid-column:1/-1}
.preferences.extra{font-size:23px}
.actions{flex-wrap:wrap;gap:8px}
h2{font-size:1.14em;color:var(--strong)}
.btn{min-height:48px}
dl{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:10px;margin:0}
dl>div{padding:12px 15px;border-radius:14px;background:#f4f8f4}
dl>div:only-child{grid-column:1/-1}
dt,summary{font-weight:600;color:var(--g)}
.notice{background:#fff4e4;color:#613d19}
.notice dt{color:#8b4715}
dd{margin:5px 0 0;white-space:pre-line}
summary{cursor:pointer;padding:6px 0;min-height:42px}
.editor .field span{font-weight:600}
.editor small,.editor .muted{font-size:.92em;color:var(--sub);font-weight:400}
.editor textarea{line-height:1.45}
.footer{display:grid;grid-template-columns:minmax(0,1fr) minmax(0,2fr);gap:12px}
.footer button{padding-inline:6px}
@media (max-width:680px){
  dl{grid-template-columns:minmax(0,1fr)}
  .actions button{padding-inline:10px}
  .actions h2{gap:6px}
  .meal{padding:14px}
}
@media (max-width:380px){
  .actions h2 svg{display:none}
  .extra .actions button{width:100%}
  .editor .field span{flex-wrap:wrap;gap:0 8px}
}
</style>
