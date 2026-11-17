<script setup>
import { ref, watch } from 'vue'

const props = defineProps({
  courses: {
    type: Array,
    default: () => []
  },
  selectedCourses: {
    type: Array,
    default: () => []
  }
})

const courseDraft = ref([...props.selectedCourses])

watch(
  () => props.selectedCourses,
  (courses) => {
    courseDraft.value = [...courses]
  },
  { deep: true }
)

const emit = defineEmits(['apply-filters', 'cancel'])

function applyFilters() {
  emit('apply-filters', [...courseDraft.value])
}

function cancel() {
  emit('cancel')
}
</script>

<template>
  <section aria-label="Course filters">
    <h1>Choose courses</h1>

    <ul>
      <li v-for="course in props.courses" :key="course">
        <label>
          <input
            v-model="courseDraft"
            type="checkbox"
            :value="course"
          />
          {{ course }}
        </label>
      </li>
    </ul>

    <button type="button" @click="cancel">Cancel</button>
    <button type="button" @click="applyFilters">Apply</button>
  </section>
</template>