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
 *   add()                   the user asked to add an event on this day
 *   delete(id)              id: event.id;
 *                           request the event to be deleted
 *   mark-done(id, completed) id: event.id; completed: requested completed state
 *   vote({eventId, vote})   eventId: event.id, vote: 1 | 0 | -1;
 *                           set the user's vote for the event
 */

import { computed } from 'vue';
import EventView from './EventView.vue';
import { Plus, X } from '@lucide/vue';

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

const emit = defineEmits(['close', 'add', 'mark-done', 'vote', 'delete'])

//The "YY-MM-DD" date parses as UTC and can show the wrong day,
//so the date is built locally

const day = computed( () => {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(props.date)
  const d = match
    ? new Date(Number(match[1]), Number(match[2]) - 1, Number(match[3]))
    : new Date(props.date)

  return Number.isNaN(d.getTime()) ? null : d
})

const displayDate = computed(() => day.value
  ? day.value.toLocaleDateString(undefined, { month: 'long', day: 'numeric' })
  : props.date)

</script>

<template>
  <section aria-label="Events for this day">
    <header>
      <h1>{{ displayDate }}</h1>
      <div class="actions">
        <button type="button" class="icon" aria-label="Add an event on this day" @click="emit('add')">
          <Plus :size="20" />
        </button>
        <button type="button" class="icon" aria-label="Close" @click="emit('close')">
          <X :size="20" />
        </button>
      </div>
    </header>

    <p v-if="props.events.length === 0" class="empty">Nothing due or scheduled.</p>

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
  </section>
</template>

<style scoped>
section {
  padding: 20px 24px 8px;
  color: var(--app-fg);
}

header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding-bottom: 14px;
  border-bottom: var(--app-line-strong) solid var(--app-primary);
}

h1 {
  margin: 0;
  font-size: var(--app-text-title);
  font-weight: var(--app-weight-strong);
  line-height: 1.2;
}

.actions {
  display: flex;
  gap: 4px;
}

.icon {
  width: 36px;
  min-height: 36px;
  padding: 0;
  display: grid;
  place-items: center;
  border-color: transparent;
  background: transparent;
  color: var(--app-fg-muted);
}

.empty {
  margin: 0;
  padding: 32px 0;
  text-align: center;
  color: var(--app-fg-muted);
}

ul {
  list-style: none;
  padding: 0;
  margin: 0;
}

li + li {
  border-top: var(--app-line) solid var(--app-border);
}

@media (max-width: 480px) {
  section {
    padding: 16px 16px 4px;
  }
}
</style>
