<script setup>
import { reactive } from 'vue'

const props = defineProps({
  // The parent supplies the valid course choices.
  courses: {
    type: Array,
    default: () => []
  }
})

const emit = defineEmits(['submit', 'cancel'])

const draft = reactive({
  name: '',
  course: '',
  type: 'deadline',
  whenLocal: '',
  locationOrLink: ''
})

function submit() {
  //check rules for length. (name < 35 chars), (locationOrLink < 35 chars (for type exam))
  // , (locationOrLink < 100 chars (for type deadline))

  if (draft.name.length > 35){
    alert('Name must be 35 characters or less')
    return
  }
  if (draft.locationOrLink && draft.type === 'exam' && draft.locationOrLink.length > 35){
    alert('Location must be 35 characters or less')
    return
  }
  if (draft.locationOrLink && draft.type === 'deadline' && draft.locationOrLink.length > 100){
    alert('Link must be 100 characters or less')
    return
  }
  //emits event data to ContributeController
  emit('submit', { ...draft })
}

function cancel() {
  //first reset draft fiels then emit cancel.
  draft.name = ''
  draft.course = ''
  draft.type = 'deadline'
  draft.whenLocal = ''
  draft.locationOrLink = ''
  emit('cancel')
}
</script>

<template>
  <section aria-labelledby="add-event-title">
    <h1 id="add-event-title">Add an event</h1>

    <form @submit.prevent="submit">
      <label>
        Name
        <input v-model="draft.name" required/>
      </label>

      <label>
        Course
        <select v-model="draft.course" required>
          <option disabled value="">Choose a course</option>
          <option v-for="course in props.courses" :key="course" :value="course">
            {{ course }}
          </option>
        </select>
      </label>

      <label>
        Type
        <select v-model="draft.type">
          <option value="deadline">Deadline</option>
          <option value="exam">Exam</option>
          <option value="studySession">Study session</option>
        </select>
      </label>

      <label>
        Date and time
        <input v-model="draft.whenLocal" type="datetime-local" required/>
      </label>

      <label>
        Location or link
        <input v-model="draft.locationOrLink"/>
      </label>

      <button type="button" @click="cancel">Cancel</button>
      <button type="submit">Add event</button>
    </form>
  </section>
</template>