<script setup>

import { ref, onMounted } from 'vue'
import MonthView from './views/MonthView.vue'

const health = ref('checking...')

onMounted(async () => {
  try {
    const response = await fetch('/api/health')
    health.value = response.ok ? await response.text() : `error ${response.status}`
  } catch {
    health.value = 'server unreachable'
  }
})
</script>

<template>
  <h1>Hello from G'daay UBC</h1>
  <p>Server health: {{ health }}</p>
</template>
