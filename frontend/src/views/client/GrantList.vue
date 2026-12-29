<script setup lang="ts">
import type { Grant } from '../../types'
import { grantLabel } from './familyAccess'

defineProps<{ grants: Grant[] }>()
defineEmits<{ revoke: [target: number | 'all']; contact: [] }>()
</script>

<template>
  <div v-if="grants.length" class="grants">
    <p>本次入住已授权 {{ grants.length }} 位家属，您可随时撤回。</p>
    <ul>
      <li v-for="person in grants" :key="person.accountId">
        <div>
          <strong>{{ grantLabel(person, grants) }}</strong>
          <span v-if="person.kinship">{{ person.kinship }}</span>
          <p>{{ person.scope === 'CARE' ? '入住资料和照护摘要' : '仅入住资料' }}</p>
        </div>
        <button class="btn outline" :aria-label="grants.length > 1 ? '撤回' + grantLabel(person, grants) + '的授权' : undefined"
                @click="$emit('revoke', person.accountId)">{{ grants.length > 1 ? '单独撤回' : '撤回授权' }}</button>
      </li>
    </ul>
    <button v-if="grants.length > 1" class="btn outline all" @click="$emit('revoke', 'all')">撤回全部授权</button>
  </div>
  <template v-else>
    <p>目前未向家属共享信息。如需开通，请联系前台核实。</p>
    <button class="btn outline" @click="$emit('contact')">联系前台</button>
  </template>
</template>

<style scoped>
.grants { display:grid; grid-template-columns:minmax(0,1fr); gap:18px }
p { color:#405b4b }
ul { padding:0; margin:0; list-style:none }
li { display:flex; flex-wrap:wrap; align-items:center; justify-content:space-between; gap:14px }
li + li { margin-top:16px; padding-top:16px; border-top:1px solid var(--line) }
li div { min-width:0 }
li p { margin-top:6px }
strong { font-size:1.12em; color:var(--ink) }
span { display:inline-block; max-width:calc(100% - 8px); margin-left:8px; padding:2px 9px; border-radius:8px; background:var(--soft); color:var(--strong) }
.all { color:#9d402d; border-color:#e4bdb0 }
</style>
