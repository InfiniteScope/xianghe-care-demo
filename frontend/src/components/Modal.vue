<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount } from 'vue'
import { X } from 'lucide-vue-next'
defineProps<{title:string}>()
const emit = defineEmits<{close:[]}>()
const dialog = ref<HTMLDialogElement>()
onMounted(()=> dialog.value?.showModal())
onBeforeUnmount(()=>dialog.value?.close())
</script>
<template>
  <dialog ref="dialog" :aria-label="title" @cancel.prevent="emit('close')">
    <div class="split heading">
      <h2>{{ title }}</h2>
      <button type="button" class="close" aria-label="关闭" @click="emit('close')"><X :size="22"/></button>
    </div>
    <div class="body"><slot /></div>
  </dialog>
</template>
<style scoped>
dialog{width:min(530px,calc(100% - 24px));max-width:none;max-height:90dvh;padding:0;color:var(--ink);border:0;border-radius:24px;box-shadow:0 16px 80px #081e1830;scroll-padding-block:80px 16px;overscroll-behavior:contain}
dialog::backdrop{background:#0e2c244d;backdrop-filter:blur(2px)}
.heading{padding:16px 23px;background:#fff;border-bottom:1px solid var(--line);position:sticky;top:0;z-index:3}
.close:hover{color:var(--g);background:var(--soft)}
.close{display:grid;place-items:center;width:42px;height:42px;background:var(--bg);border-radius:50%;flex-shrink:0}
.body{padding:22px;overflow-wrap:anywhere}
@media(max-width:550px),(max-height:500px){.body{padding:16px}.heading{padding:9px 16px}dialog{max-height:96dvh}}
@media(prefers-reduced-motion:no-preference) {
  dialog[open]{animation:open-dialog .23s var(--ease)}
  dialog[open]::backdrop{animation:dim .18s ease-out}
  @keyframes open-dialog{from{opacity:.2;transform:translateY(10px) scale(.985)}}
  @keyframes dim{from{opacity:0}}
}
@media(min-width:800px){dialog:has(.registration){width:620px}}
dialog:has(.identity-picker){width:min(744px,calc(100% - 24px))}
</style>
