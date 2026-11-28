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
  toolbarTitleClass: 'calendar-title',
  dayCellClass: (cell) => cell.isOther ? 'calendar-day-cell calendar-day-other' : 'calendar-day-cell',
  fixedWeekCount: false,
  height: '100%',
  expandRows: true,
  eventClass: 'calendar-event-badge',
  dateClick: dayClick,
  datesSet: (info) => emit("range-change", { start: info.start, end: info.end }),
  events: props.events
}));
</script>

<template>
<div class="calendar">
  <FullCalendar :options="calendarOptions" />
</div>
</template>

<style>
/* monarch's classes are hashed, so the outer card is reached by position to square it off edge to edge */
.calendar {
  height: 100%;
}

.calendar > div > div:first-child {
  border-radius: 0;
  border-left: 0;
  border-right: 0;
}

.calendar-title {
  font-size: var(--app-text-title);
  font-weight: var(--app-weight-strong);
}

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

/* dimmed with paler colours rather than opacity, so the dates and event text keep aa contrast
   (muted on surface is 5.0:1, soft text on the grey badge is 9.2:1) */
.calendar-day-other {
  --fc-monarch-event: var(--app-border);
  --fc-monarch-event-contrast: var(--app-fg-soft);
  --fc-monarch-foreground: var(--app-fg-muted);
  --fc-monarch-faint-foreground: var(--app-fg-muted);
  --fc-monarch-muted-foreground: var(--app-fg-muted);
  background: var(--app-surface);
}

.calendar-event-badge,
.calendar-event-badge * {
  pointer-events: none !important;
}
</style>
