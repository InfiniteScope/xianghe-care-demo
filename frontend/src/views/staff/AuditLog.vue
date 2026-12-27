<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { Search, ChevronRight } from 'lucide-vue-next'
import type { Audit } from '../../types'
import { stamp } from './common'

const props = defineProps<{ events: Audit[]; preview: boolean }>()
defineEmits<{ more: [] }>()
const query = ref('')
const type = ref('')
const limit = ref(props.preview ? 5 : 20)
const actions = computed(() => [...new Set(props.events.map(e => e.action))])
const entries = computed(() => props.events.filter(e => (!type.value || type.value === e.action)
  && (e.actor + e.action + e.detail).includes(query.value.trim())))
watch([type, query], () => { limit.value = 20 })
</script>

<template>
  <section class="card log">
    <div class="staff-tools" v-if="preview">
      <h2>近期操作</h2><button class="link" @click="$emit('more')">查看更多<ChevronRight :size="16"/></button>
    </div>
    <div v-else class="staff-tools">
      <select v-model="type" aria-label="记录类型">
        <option value="">全部类型</option>
        <option v-for="action in actions" :key="action" :value="action">{{ action }}</option>
      </select>
      <label class="staff-search">
        <Search :size="18"/><input type="search" v-model="query" aria-label="搜索操作日志" placeholder="搜索记录或经办人">
      </label>
    </div>
    <p v-if="!preview && events.length >= 300" class="secondary">当前可查询最近 300 条操作。</p>
    <article class="entry" v-for="e in entries.slice(0, limit)" :key="e.id">
      <span class="chip" :class="{ amber: e.action.includes('退住') || e.action.includes('停用') }">{{ e.action }}</span>
      <span class="details">{{ e.detail }}</span>
      <span class="secondary">{{ e.actor }}</span>
      <time class="secondary">{{ stamp(e.createdAt) }}</time>
    </article>
    <p v-if="!entries.length" class="empty">没有符合条件的操作记录</p>
    <button v-if="!preview && limit < entries.length" class="btn outline more" @click="limit += 20">查看更多</button>
  </section>
</template>

<style scoped>
.log{container-type:inline-size}
select{max-width:180px}
.entry{display:grid;gap:14px;align-items:center;grid-template-columns:140px minmax(0,1fr) 85px auto}
.entry .chip{justify-self:start;white-space:normal}
@container(max-width:660px){
  .entry{grid-template-columns:1fr auto;gap:8px}
  .entry .details{grid-column:1/-1;grid-row:2}
  .entry span.secondary{grid-column:2;grid-row:1}
  .entry time{grid-column:1/-1}
  h2{font-size:18px}
}
</style>
