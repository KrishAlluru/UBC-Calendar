<script setup>
/**
 * FilterView: panel for choosing which events are shown.
 * Does not filter anything itself; the parent applies the result.
 *
 * Props (the currently applied filters):
 *   courses: string[]          all selectable course codes
 *   selectedCourses: string[]  courses currently shown
 *   selectedTypes: string[]    'deadline' | 'exam' | 'studySession'
 *   showCompleted: boolean     whether completed events are shown
 *
 * Emits:
 *   apply-filters({ courses, types, showCompleted })  the user's new choices
 *   cancel()                                          unapplied changes discarded
 *
 * Draft invariant:
 *   courseDraft, typeDraft and completedDraft are scratch copies the user edits.
 *   They match the props whenever the panel opens or the props change, and are
 *   only sent to the parent on Apply.
 */

import { ref, watch } from 'vue'

const props = defineProps({
  courses: {
    type: Array,
    default: () => []
  },
  selectedCourses: {
    type: Array,
    default: () => []
  },
  // Defaults to all types so everything is visible until the user filters (#31)
  selectedTypes: {
    type: Array,
    default: () => ['deadline', 'exam', 'studySession']
  },
  showCompleted: {
    type: Boolean,
    default: true
  }
})

const courseDraft = ref([...props.selectedCourses])
const typeDraft = ref([...props.selectedTypes])
const completedDraft = ref(props.showCompleted)

watch(
  () => props.selectedCourses,
  (courses) => {
    courseDraft.value = [...courses]
  },
  { deep: true }
)

watch(
  () => props.selectedTypes,
  (types) => {
    typeDraft.value = [...types]
  },
  { deep: true }
)

watch(
  () => props.showCompleted,
  (value) => {
    completedDraft.value = value
  }
)

const emit = defineEmits(['apply-filters', 'cancel'])

function applyFilters() {
  emit('apply-filters', {
    courses: [...courseDraft.value],
    types: [...typeDraft.value],
    showCompleted: completedDraft.value
  })
}

function cancel() {
  // discard unapplied changes
  courseDraft.value = [...props.selectedCourses]
  typeDraft.value = [...props.selectedTypes]
  completedDraft.value = props.showCompleted
  emit('cancel')
}
</script>

<template>
  <section aria-labelledby="filter-title">
    <h1 id="filter-title">Filters</h1>

    <fieldset>
      <legend>Courses</legend>
      <ul>
        <li v-for="course in props.courses" :key="course">
          <label>
            <input v-model="courseDraft" type="checkbox" :value="course" />
            {{ course }}
          </label>
        </li>
      </ul>
    </fieldset>

    <fieldset>
      <legend>Event types</legend>
      <ul>
        <li>
          <label>
            <input v-model="typeDraft" type="checkbox" value="deadline" />
            Deadline
          </label>
        </li>
        <li>
          <label>
            <input v-model="typeDraft" type="checkbox" value="exam" />
            Exam
          </label>
        </li>
        <li>
          <label>
            <input v-model="typeDraft" type="checkbox" value="studySession" />
            Study session
          </label>
        </li>
      </ul>
    </fieldset>

    <label>
      <input v-model="completedDraft" type="checkbox" />
      Show events I've marked as completed
    </label>

    <div>
      <button type="button" @click="cancel">Cancel</button>
      <button type="button" @click="applyFilters">Apply</button>
    </div>
  </section>
</template>

<style scoped>
/* touch targets are atleast 40x40px (#9) */ 
label {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 40px;
}
input[type='checkbox'] {
  width: 24px;
  height: 24px;
}
button {
  min-width: 40px;
  min-height: 40px;
}
ul {
  list-style: none;
  padding: 0;
  margin: 0;
}
</style>