<script setup lang="ts">
import { CloudOff, LoaderCircle, RefreshCw, SearchX } from 'lucide-vue-next'
defineProps<{ title:string; hint?:string; action?:string; state:'loading'|'empty'|'error' }>()
defineEmits<{ retry:[] }>()
</script>

<template>
  <section class="page-state card" :class="state" :role="state==='error'?'alert':'status'">
    <LoaderCircle v-if="state==='loading'" class="spinner" :size="27" aria-hidden="true"/>
    <SearchX v-else-if="state==='empty'" :size="27" aria-hidden="true"/>
    <CloudOff v-else :size="27" aria-hidden="true"/>
    <strong>{{ title }}</strong>
    <p v-if="hint" class="muted">{{ hint }}</p>
    <button v-if="action" type="button" class="btn outline" @click="$emit('retry')">
      <RefreshCw :size="18" aria-hidden="true"/>{{ action }}
    </button>
  </section>
</template>

<style scoped>
.page-state { display:grid; gap:9px; padding:clamp(20px,4vw,44px) 16px; justify-items:center; text-align:center }
.page-state strong { font-size:1.16em }
.page-state svg { color:var(--g) }
.page-state.error { color:var(--ink); background:var(--paper) }
.page-state.error>svg { color:var(--accent) }
button { margin-top:9px }
.spinner { animation:spin .9s linear infinite }
@keyframes spin { to { transform:rotate(360deg) } }
</style>
