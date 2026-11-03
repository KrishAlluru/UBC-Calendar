<script setup>
// A day supplied by the parent has a date, a display label, and its events.
// The parent/controller is responsible for calculating which days to show.
const props = defineProps({
  monthLabel: {
    type: String,
    required: true
  },
  days: {
    type: Array,
    default: () => []
  }
})


const emit = defineEmits(["select-day", "select-filter", "select-add"])


function openDayView(day) {
  emit("select-day", day.date)
}
function openFilterView() {
  emit("select-filter")
}
function openAddView() {
    emit("select-add")
}
</script>

<template>
  <button .filterButton @click="openFilterView">
    <!-- Filter Icon -->
  </button>
  <button .AddButton @click="openAddView">
    <!-- Add Icon -->
  </button>

  <section aria-label="Course calendar">
    <h1>{{ props.monthLabel }}</h1>

    <ol>
      <li v-for="day in props.days" :key="day.date">
        <button type="button" @click="openDayView(day)">
          {{ day.label }}
        </button>

        <ul>
          <li v-for="event in day.events" :key="event.id">
            <p>{{ event.name }} - {{ event.course }}</p>
          </li>
        </ul>
      </li>
    </ol>
  </section>
</template>