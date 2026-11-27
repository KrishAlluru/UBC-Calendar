<script setup>
/**
 * MonthView: main screen of the app featuring an event calendar.
 *
 * Props:
 *   courses: string[]  valid course codes to choose from
 *   events:  object[]  events to display in the calendar
 *
 */
import { ref, reactive } from "vue"
import { Filter, Plus } from "lucide-vue-next"

import Calendar from "./Calendar.vue"
import DayView from "./DayView.vue";
import OverlayPanel from "./OverlayPanel.vue";
import AddView from "./AddView.vue";
import FilterView from "./FilterView.vue"

// A day supplied by the parent has a date, a display label, and its events.
// The parent/controller is responsible for calculating which days to show.
const props = defineProps({
  courses: {
    type: Array,
    required: true
  },
  events: {
    type: Array,
    required: true
  }
})

const dayPanel = reactive({
  isOpen: false,
  date: "",
  events: []
})

const addOpen = ref(false)
const filterOpen = ref(false)

function openDayView(date) {
  dayPanel.date = date
  dayPanel.isOpen = true
  dayPanel.events = props.events.filter( (e) => e.date === date )
}
function openFilterView() {
  filterOpen.value = true
}
function openAddView() {
  addOpen.value = true
}
</script>


<template>
  <div class="top-bar">
    <button class="top-bar-button" @click="openFilterView" aria-label="Filter button">
      <Filter/>
    </button>
    <button class="top-bar-button" @click="openAddView" aria-label="Add item button">
      <Plus/>
    </button>
  </div>

  <section aria-label="Course calendar">
    <Calendar @day-clicked = "openDayView" :events="props.events"/>

    <OverlayPanel v-if="dayPanel.isOpen || addOpen || filterOpen">
      <DayView v-if="dayPanel.isOpen"
        @close="dayPanel.isOpen = false"
        :date="dayPanel.date"
        :events="dayPanel.events"
      />

      <AddView v-if="addOpen"
        :courses="props.courses"
        @cancel="addOpen = false"
        @submit="addOpen = false"
      />
      <FilterView v-if="filterOpen"
        :courses="props.courses"
        @cancel="filterOpen = false"
        @apply-filters="filterOpen = false"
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