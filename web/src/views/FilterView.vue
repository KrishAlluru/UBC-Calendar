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
section {
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 16px;
  padding: 18px;
  color: #0f172a;
  box-shadow: 0 8px 24px rgba(15, 23, 42, 0.06);
}

h1 {
  margin: 0 0 16px;
  padding-bottom: 12px;
  border-bottom: 1px solid #e2e8f0;
  font-size: 1.25rem;
  font-weight: 700;
  line-height: 1.3;
  color: #0f172a;
}

fieldset {
  margin: 0 0 12px;
  padding: 12px 14px;
  background: #ffffff;
  border: 1px solid #e2e8f0;
  border-left: 4px solid #4f46e5;
  border-radius: 12px;
}

legend {
  padding: 0 6px;
  font-size: 0.85rem;
  font-weight: 700;
  color: #4f46e5;
}

/* touch targets are atleast 40x40px (#9) */
label {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 40px;
  font-size: 0.925rem;
  font-weight: 500;
  color: #1e293b;
  cursor: pointer;
}

section > label {
  margin-top: 4px;
  padding: 6px 12px;
  background: #ffffff;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
}

input[type='checkbox'] {
  width: 24px;
  height: 24px;
  margin: 0;
  accent-color: #4f46e5;
  cursor: pointer;
}

ul {
  list-style: none;
  padding: 0;
  margin: 0;
}

div {
  display: flex;
  gap: 10px;
  margin-top: 16px;
}

button {
  min-width: 64px;
  min-height: 40px;
  padding: 0 16px;
  border-radius: 10px;
  border: 1px solid #cbd5e1;
  background: #ffffff;
  color: #334155;
  font-size: 0.9rem;
  font-weight: 600;
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease, color 0.15s ease;
}

button:hover {
  background: #f1f5f9;
  border-color: #94a3b8;
}

button:last-child {
  background: #4f46e5;
  border-color: #4f46e5;
  color: #ffffff;
}

button:last-child:hover {
  background: #4338ca;
  border-color: #4338ca;
}
</style>