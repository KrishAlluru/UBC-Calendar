<script setup>
import { ref, onMounted } from 'vue'

const health = ref('checking...')

onMounted(async () => {
  try {
    const res = await fetch('/api/health')
    health.value = res.ok ? await res.text() : `error ${res.status}`
  } catch {
    health.value = 'server unreachable'
  }
})
</script>

<template>
  <h1>Hello from G'daay UBC</h1>
  <p>Server health: {{ health }}</p>
</template>
