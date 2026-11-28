<!-- A component used to set up and display an instance of a fullCalendar
 month-long day grid -->

<script setup>
import FullCalendar from "@fullcalendar/vue3"
import themePlugin from "@fullcalendar/vue3/themes/monarch"
import dayGridPlugin from "@fullcalendar/vue3/daygrid"
import interactionPlugin from "@fullcalendar/vue3/interaction"

// Stylesheets
import '@fullcalendar/vue3/skeleton.css'
import '@fullcalendar/vue3/themes/monarch/theme.css'
import '@fullcalendar/vue3/themes/monarch/palettes/purple.css'
import { computed } from "vue"

const emit = defineEmits(["day-clicked", "range-change"])

const props = defineProps({
  events: {
    type: Array,
    required: true
  }
})

function dayClick(info) {
  emit("day-clicked", info.dateStr)
}

const calendarOptions = computed(() => ({
  plugins: [themePlugin, dayGridPlugin, interactionPlugin],
  initialView: "dayGridMonth",
  weekends: true,
  headerToolbar: {
    left: 'prev',
    center: 'title',
    right: 'next'
  },
  dayCellClass: 'calendar-day-cell',
  eventClass: 'calendar-event-badge',
  dateClick: dayClick,
  datesSet: (info) => emit("range-change", { start: info.start, end: info.end }),
  events: props.events
}));
</script>

<template>
<FullCalendar :options="calendarOptions" />
</template>

<style>
.calendar-day-cell {
  cursor: pointer;
}

@media (hover: hover) {
  .calendar-day-cell {
    transition: background-color 150ms ease, box-shadow 150ms ease;
  }

  .calendar-day-cell:hover {
    background-color: var(--fc-monarch-muted, rgb(103 80 164 / 10%)) !important;
    box-shadow: inset 0 0 0 2px var(--fc-monarch-primary, #6750a4);
  }
}

.calendar-event-badge,
.calendar-event-badge * {
  pointer-events: none !important;
}
</style>
