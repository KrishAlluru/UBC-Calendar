<script setup>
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

const emit = defineEmits(["close"])

function close() {
  emit('close')
}
</script>

<template>
  <section aria-label="Events for this day">
    <h1>{{ props.date }}</h1>

    <p v-if="props.events.length === 0">No events for this day.</p>

    <ul v-else>
      <li v-for="event in props.events" :key="event.id">
        <EventView .event="event"/>
      </li>
    </ul>

    <button type="button" @click="close">Close</button>
  </section>
</template>