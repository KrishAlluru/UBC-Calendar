  <script setup>
/**
 * MonthView: main screen of the app featuring an event calendar.
 *
 * Props:
 *   courses:         string[]  valid course codes to choose from
 *   events:          object[]  events to display in the calendar, each with a local `date`
 *   selectedCourses: string[]  the applied course filter, passed to FilterView
 *   selectedTypes:   string[]  the applied type filter, passed to FilterView
 *   showCompleted:   boolean   whether completed events are shown, passed to FilterView
 *   addOpen:         boolean   whether AddView is shown; the parent decides, since it closes
 *                              only once the server accepts the event
 *
 * Emits:
 *   range-change({ start, end })  the calendar now shows these local days, end exclusive
 *   apply-filters(filters)        as FilterView emits it
 *   select-add()                  the user asked to add an event, from the top bar or a DayView
 *   close-add()                   the user cancelled AddView
 *   submit(draft)                 as AddView emits it
 *   vote(id, vote), mark-done(id, completed), open-link(event), delete(id)
 *                                 as DayView emits them
 */
import { ref, computed } from "vue"
import { Filter, Plus } from "@lucide/vue"

import Calendar from "./Calendar.vue"
import DayView from "./DayView.vue";
import OverlayPanel from "./OverlayPanel.vue";
import AddView from "./AddView.vue";
import FilterView from "./FilterView.vue"

const props = defineProps({
  courses: {
    type: Array,
    required: true
  },
  events: {
    type: Array,
    required: true
  },
  selectedCourses: {
    type: Array,
    default: () => []
  },
  selectedTypes: {
    type: Array,
    default: () => ['deadline', 'exam', 'studySession']
  },
  showCompleted: {
    type: Boolean,
    default: true
  },
  addOpen: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits([
  'range-change', 'apply-filters', 'select-add', 'close-add', 'submit',
  'vote', 'mark-done', 'open-link', 'modify', 'delete'
])

const openDate = ref(null)
// the day AddView starts on when it was opened from a DayView, else null
const addDate = ref(null)
const filterOpen = ref(false)

// computed so the open day picks up new votes when the parent reloads events
const dayEvents = computed(() => props.events.filter((e) => e.date === openDate.value))

function openDayView(date) {
  openDate.value = date
}
// add is left out so a stray tap doesn't throw away a half-written event
function closeOverlay() {
  openDate.value = null
  filterOpen.value = false
}
function startAdd(date) {
  addDate.value = date
  openDate.value = null
  emit('select-add')
}
function openFilterView() {
  filterOpen.value = true
}
function applyFilters(filters) {
  filterOpen.value = false
  emit('apply-filters', filters)
}
</script>


<template>
  <div class="top-bar">
    <button class="top-bar-button" @click="openFilterView" aria-label="Filter button">
      <Filter/>
    </button>
    <span class="brand">UBC Deadlines</span>
    <button class="top-bar-button" @click="startAdd(null)" aria-label="Add item button">
      <Plus/>
    </button>
  </div>

  <section aria-label="Course calendar">
    <Calendar
      @day-clicked="openDayView"
      @range-change="(range) => emit('range-change', range)"
      :events="props.events"
    />

    <OverlayPanel v-if="openDate || props.addOpen || filterOpen" @close="closeOverlay">
      <DayView v-if="openDate"
        @close="openDate = null"
        @add="startAdd(openDate)"
        @mark-done="(id, completed) => emit('mark-done', id, completed)"
        @vote="(v) => emit('vote', v)"
        @modify="(id) => emit('modify', id)"
        @delete="(id) => emit('delete', id)"
        :date="openDate"
        :events="dayEvents"
      />

      <AddView v-if="props.addOpen"
        :courses="props.courses"
        :date="addDate"
        @cancel="emit('close-add')"
        @submit="(draft) => emit('submit', draft)"
      />
      <FilterView v-if="filterOpen"
        :courses="props.courses"
        :selected-courses="props.selectedCourses"
        :selected-types="props.selectedTypes"
        :show-completed="props.showCompleted"
        @cancel="filterOpen = false"
        @apply-filters="applyFilters"
      />
    </OverlayPanel>
  </section>
</template>

<style>
.top-bar {
  display: flex;
  justify-content: space-between;
  padding: 6px 8px;
  background: var(--app-primary);
  border-bottom: var(--app-stripe);
  color: var(--app-primary-fg);
}
.brand {
  align-self: center;
  font-size: var(--app-text-body);
  font-weight: var(--app-weight-strong);
  letter-spacing: 0.02em;
}

.top-bar-button {
  width: 40px;
  height: 40px;
  border-radius: var(--app-radius-sm);
  background-color: transparent;
  color: inherit;
  border: none;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  padding: 0;
  transition: background-color 0.2s ease;
}

.top-bar-button:hover {
  background-color: rgb(255 255 255 / 12%);
  border-color: transparent;
}
</style>