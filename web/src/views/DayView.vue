<script setup>
/**
 * DayView: shows all events for one day.
 *
 * Props:
 *   date: string            the day to show, as 'YYYY-MM-DD' in the user's local time
 *   events: object[]        events on that day that already pass the user's filters
 *                           (the parent does the filtering)
 *
 * Emits:
 *   close()                 the user dismissed the view
 *   delete(id)              id: event.id;
 *                           request the event to be deleted
 *   mark-done(id, completed) id: event.id; completed: requested completed state
 *   vote({eventId, vote})   eventId: event.id, vote: 1 | 0 | -1;
 *                           set the user's vote for the event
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

const emit = defineEmits(['close', 'mark-done', 'vote', 'delete'])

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

</script>

<template>
  <section aria-label="Events for this day">
    <h1>{{displayDate}}</h1>

    <p v-if="props.events.length === 0">No events for this day.</p>

    <ul v-else>
      <li v-for="event in props.events" :key="event.id">
        <EventView 
          :event="event"
          @mark-done="(completed) => emit('mark-done', event.id, completed)"
          @vote="$emit('vote', { eventId: event.id, vote: $event })"
          @delete="emit('delete', event.id)"
        />
      </li>
    </ul>

    <button type="button" @click="emit('close')">Close</button>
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
  margin: 0 0 14px;
  padding-bottom: 12px;
  border-bottom: 1px solid #e2e8f0;
  font-size: 1.25rem;
  font-weight: 700;
  line-height: 1.3;
  color: #0f172a;
}

p {
  margin: 0;
  padding: 20px 14px;
  text-align: center;
  color: #64748b;
  background: #ffffff;
  border: 1px dashed #cbd5e1;
  border-radius: 12px;
}

ul {
  list-style: none;
  padding: 0;
  margin: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

li {
  background: #ffffff;
  border: 1px solid #e2e8f0;
  border-left: 4px solid #4f46e5;
  border-radius: 12px;
  padding: 14px;
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.04);
  transition: transform 0.15s ease, box-shadow 0.15s ease;
}

li:hover {
  transform: translateY(-1px);
  box-shadow: 0 6px 14px rgba(15, 23, 42, 0.07);
}

button {
  margin-top: 14px;
  min-width: 64px;
  min-height: 40px;
  padding: 0 16px;
  border-radius: 10px;
  border: 1px solid #cbd5e1;
  background: #ffffff;
  color: #334155;
  font-weight: 600;
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease;
}

button:hover {
  background: #f1f5f9;
  border-color: #94a3b8;
}
</style>
