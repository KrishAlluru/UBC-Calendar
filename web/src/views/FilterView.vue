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
  padding: 20px 24px;
  color: var(--app-fg);
  box-shadow: var(--app-shadow);
}

h1 {
  margin: 0 0 16px;
  padding-bottom: 12px;
  border-bottom: var(--app-line) solid var(--app-border);
  font-size: var(--app-text-title);
  font-weight: var(--app-weight-strong);
  line-height: 1.3;
  color: var(--app-fg);
}

fieldset {
  margin: 0 0 12px;
  padding: 12px 14px;
  background: var(--app-bg);
  border: var(--app-line) solid var(--app-border);
  border-left: var(--app-stripe);
  border-radius: var(--app-radius);
}

legend {
  padding: 0 6px;
  font-size: var(--app-text-sub);
  font-weight: var(--app-weight-strong);
  color: var(--app-primary);
}

/* touch targets are atleast 40x40px (#9) */
label {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 40px;
  font-size: var(--app-text-body);
  font-weight: var(--app-weight);
  color: var(--app-fg-soft);
  cursor: pointer;
}

section > label {
  margin-top: 4px;
  padding: 6px 12px;
  background: var(--app-bg);
  border: var(--app-line) solid var(--app-border);
  border-radius: var(--app-radius);
}

input[type='checkbox'] {
  width: 24px;
  height: 24px;
  margin: 0;
  accent-color: var(--app-primary);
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
  border-radius: var(--app-radius-sm);
  border: var(--app-line) solid var(--app-border-strong);
  background: var(--app-bg);
  color: var(--app-fg-soft);
  font-size: var(--app-text-sub);
  font-weight: var(--app-weight-strong);
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease, color 0.15s ease;
}

button:hover {
  background: var(--app-hover);
  border-color: var(--app-border-hover);
}

button:last-child {
  background: var(--app-primary);
  border-color: var(--app-primary);
  color: var(--app-bg);
}

button:last-child:hover {
  background: var(--app-primary-over);
  border-color: var(--app-primary-over);
}
</style>