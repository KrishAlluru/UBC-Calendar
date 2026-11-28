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
 *   select-add()                  the user asked to add an event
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
const filterOpen = ref(false)

// computed so the open day picks up new votes when the parent reloads events
const dayEvents = computed(() => props.events.filter((e) => e.date === openDate.value))

function openDayView(date) {
  openDate.value = date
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
    <button class="top-bar-button" @click="emit('select-add')" aria-label="Add item button">
      <Plus/>
    </button>
  </div>

  <section aria-label="Course calendar">
    <Calendar
      @day-clicked="openDayView"
      @range-change="(range) => emit('range-change', range)"
      :events="props.events"
    />

    <OverlayPanel v-if="openDate || props.addOpen || filterOpen">
      <DayView v-if="openDate"
        @close="openDate = null"
        @mark-done="(id, completed) => emit('mark-done', id, completed)"
        @vote="(v) => emit('vote', v)"
        @modify="(id) => emit('modify', id)"
        @delete="(id) => emit('delete', id)"
        :date="openDate"
        :events="dayEvents"
      />

      <AddView v-if="props.addOpen"
        :courses="props.courses"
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
  padding-bottom: 5px;
}
.top-bar-button {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  background-color: transparent;
  border: none;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  padding: 0;
  transition: background-color 0.2s ease;
}

.top-bar-button:hover {
  background-color: rgba(0, 0, 0, 0.08);
}
</style>