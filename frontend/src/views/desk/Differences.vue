<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { CheckCircle2, ReceiptText } from 'lucide-vue-next'
import { api } from '../../api'
import type { Difference } from './people'

const props = defineProps<{ stayId: number }>()
const lines = ref<Difference[]>()
const error = ref('')
async function load() {
  error.value = ''
  try {
    lines.value = await api<Difference[]>('/stays/' + props.stayId + '/differences')
  } catch (e) {
    error.value = (e as Error).message
  }
}
onMounted(load)
</script>

<template>
  <section class="ledger" aria-label="退住对账记录">
    <h3 class="row"><ReceiptText :size="17"/>退住对账记录</h3>
    <div v-if="error" class="error" role="alert">{{ error }} <button class="link" @click="load">重试</button></div>
    <p v-else-if="!lines" role="status">正在读取差异…</p>
    <p v-else-if="!lines.length" class="muted">本单未登记差异</p>
    <ol v-else>
      <li v-for="(line, i) in lines" :key="i">
        <span>{{ i + 1 }}. {{ line.item }}</span>
        <strong>{{ line.amount > 0 ? '+' : '' }}{{ Number(line.amount).toFixed(2) }} 元</strong>
        <span class="row"><CheckCircle2 v-if="line.transferred" :size="14"/>{{ line.transferred ? '已移交财务' : '尚未移交' }}</span>
      </li>
    </ol>
  </section>
</template>

<style scoped>
.ledger { border: 1px solid var(--line); border-radius: 14px; padding: 12px 14px; font-size: 14px; }
h3 { color: var(--strong); font-size: 15px; margin-bottom: 6px; }
ol { margin: 0; list-style: none; padding: 0; }
li { display: flex; flex-wrap: wrap; align-items: baseline; gap: 5px 12px; padding-top: 7px; }
li + li { margin-top: 7px; border-top: 1px solid var(--line); }
strong { margin-left: auto; }
li .row { color: var(--g); font-size: 13px; gap: 4px; }
</style>
