<script setup>
const props = defineProps({
  event: {
    type: Object,
    required: true
  }
})

const emit = defineEmits(["open-link", "mark-done", "endorse", "mark-delete"])


function openLink() {
  emit("open-link")
}

function markDone() {
  emit("mark-done")
}

function endorse() {
  emit("endorse")
}

function markDelete() {
  emit("mark-delete")
}
</script>

<template>
  <article aria-label="Event details">
    <h1>{{ props.event.name }}</h1>
    <p>Course: {{ props.event.course }}</p>
    <p>Type: {{ props.event.type }}</p>

    <template v-if="props.event.type === 'deadline'">
      <p>Due: {{ props.event.typeFields.dueAt }}</p>
      <button v-if="props.event.typeFields.link" type="button" @click="openLink">
        Open assignment
      </button>

      <button type="button" @click="markDone">Done: {{ props.event.typeFields.markedDone }}</button>
    </template>

    <template v-else>
      <p>Starts: {{ props.event.typeFields.startAt }}</p>
      <p v-if="props.event.typeFields.endAt">
        Ends: {{ props.event.typeFields.endAt }}
      </p>
      <p>
        {{ props.event.typeFields.locationOrLink}}
      </p>
    </template>

    <template v-if="props.event.type === 'studySession'">
      <p>{{ props.event.endorsements }} people coming</p>
      <button type="button" @click="endorse">Join</button>
    </template>

    <template v-else>
      <p>Score: {{ props.event.score }}</p>
      <button type="button" @click="endorse">Endorse</button>
      <button type="button" @click="markDelete">Mark for deletion</button>
    </template>
    
  </article>
</template>