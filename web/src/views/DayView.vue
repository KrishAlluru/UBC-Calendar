<script setup>
/**
 * DayView: shows all events for one day.
 *
 * Props:
 *   date: string     the day to show, as 'YYYY-MM-DD' in the user's local time
 *   events: Event[]  events on that day that already pass the user's filters
 *                    (the parent does the filtering)
 *
 * Emits:
 *   close()            the user dismissed the view
 *   open-link(event)   the whole event, so the parent can check the link
 *                      against the verified domains (#36)
 *   mark-done(id)      event.id
 *   endorse(id)        event.id
 *   mark-delete(id)    event.id
 */

import { computed } from 'vue';
import EventView from './EventView.vue';

const props = defineProps({
  date: {
    type: String,
    required: true
  },
  events: {
    type: Array,
    default: () => []
  }
})

const emit = defineEmits(['close', 'open-link', 'mark-done', 'endorse', 'mark-delete'])

//The "YY-MM-DD" date parses as UTC and can show the wrong day,
//so the date is built locally

const displayDate = computed( () => {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(props.date)
  const d = match
    ? new Date(Number(match[1]), Number(match[2]) - 1, Number(match[3]))
    : new Date(props.date)

  if (Number.isNaN(d.getTime())) return props.date

  return d.toLocaleDateString(undefined, {
    weekday: 'long',
    year: 'numeric',
    month: 'long',
    day: 'numeric'
  })
})

function close() {
  emit('close')
}
</script>

<template>
  <section aria-label="Events for this day">
    <h1>{{displayDate}}</h1>

    <p v-if="props.events.length === 0">No events for this day.</p>

    <ul v-else>
      <li v-for="event in props.events" :key="event.id">
        <EventView 
          :event="event"
          @open-link="emit('open-link', event)"
          @mark-done="emit('mark-done', event.id)"
          @endorse="emit('endorse', event.id)"
          @mark-delete="emit('mark-delete', event.id)"
        />
      </li>
    </ul>

    <button type="button" @click="close">Close</button>
  </section>
</template>

<style scoped>
ul {
  list-style: none;
  padding: 0;
  margin: 0;
}
button {
  min-width: 40px;
  min-height: 40px;
}
</style>