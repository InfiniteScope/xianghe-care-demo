<script setup lang="ts">
import { computed, ref } from 'vue'
import { Search } from 'lucide-vue-next'
import Modal from '../../components/Modal.vue'
import type { Staff, Stay } from '../../types'
import { useSave } from './common'

const props = defineProps<{ staff: Staff[]; stays: Stay[] }>()
const emit = defineEmits<{ refresh: [] }>()
const names: Record<string,string> = { admin: '院方管理员', desk: '前台', care: '护理员' }
const query = ref('')
const current = ref<Staff>()
const team = computed(() => props.staff.filter(p => names[p.role] && (p.name.includes(query.value.trim()) || names[p.role].includes(query.value.trim()))))
const count = computed(() => {
  const result: Record<number, number> = {}
  for (const s of props.stays) if (!s.dischargedAt) result[s.nurseId] = (result[s.nurseId] || 0) + 1
  return result
})
const blocked = computed(() => current.value?.role === 'care' && current.value.active && count.value[current.value.id])
const { saving, error, submit } = useSave(() => {
  current.value = undefined
  emit('refresh')
})
function update() {
  const p = current.value
  if (!p || p.role === 'admin' || blocked.value) return
  submit('/staff/' + p.id + '/status', { active: !p.active }, p.name + '的账号已' + (p.active ? '停用' : '启用'))
}
</script>

<template>
  <section class="card">
    <div class="staff-tools">
      <h2>员工名单 · {{ team.length }} 人</h2>
      <label class="staff-search"><Search :size="18"/><input type="search" v-model="query" aria-label="搜索员工" placeholder="按姓名或岗位搜索"></label>
    </div>
    <div class="entry" v-for="p in team" :key="p.id">
      <span class="dot">{{ p.name[0] }}</span>
      <div><strong>{{ p.name }}</strong><p class="secondary">{{ names[p.role] }}</p></div>
      <span class="secondary scope">{{ p.role === 'care' ? '负责 ' + (count[p.id] || 0) + ' 位长者' : '本院区' }}</span>
      <span class="chip" :class="{amber: !p.active || !p.activated}">{{ !p.active ? '已停用' : p.activated ? '已启用' : '待激活' }}</span>
      <button v-if="p.role === 'care' || p.role === 'desk'" class="link" :class="{ stop: p.active }"
        @click="current = p; error = ''">{{ p.active ? '停用' : '启用' }}</button>
    </div>
    <div v-if="!team.length" class="empty">没有匹配的员工</div>
    <Modal v-if="current" :title="current.active ? '停用账号' : '启用账号'" @close="!saving && (current = undefined)">
      <div class="stack">
        <h3>{{ current.name }} · {{ names[current.role] }}</h3>
        <p v-if="blocked">这名护理员仍负责 {{ blocked }} 位在住长者。请先在长者档案中调整护理分工，再停用账号。</p>
        <p v-else>{{ current.active ? '停用后，员工将无法继续使用此账号。原有记录会保留。' : '启用后，员工可重新登录并使用岗位对应的功能。' }}</p>
        <p role="alert" class="error" v-if="error">{{ error }}</p>
        <button v-if="!blocked" class="btn" :class="{ danger: current.active }" :disabled="saving" @click="update">
          {{ saving ? '提交中…' : current.active ? '确认停用' : '确认启用' }}
        </button>
      </div>
    </Modal>
  </section>
</template>

<style scoped>
.entry{display:grid;grid-template-columns:auto minmax(0,1fr) minmax(0,1fr) auto 54px;align-items:center;gap:16px}
.stop{color:#a64334}
@media(max-width:600px){
  .entry{grid-template-columns:minmax(0,1fr) auto 42px;gap:4px 10px}
  .entry .dot{display:none}
  .scope{grid-column:1;grid-row:2}
  .chip,.entry .link{grid-row:1/3}
  .chip{grid-column:2}
  .entry .link{grid-column:3}
}
</style>
