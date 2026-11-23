<script setup>

/**
 * AddView: form for proposing a new event.
 *
 * Props:
 *   courses: string[]  valid course codes to choose from
 *
 * Emits:
 *   submit(payload)  payload has name, course, type, whenLocal, and
 *                    optionally endLocal, studyFormat, locationOrLink.
 *                    Times are local datetime-local strings (not UTC yet).
 *   cancel()         the draft has been reset
 *
 * Draft invariants:
 *   - endLocal is only meaningful for exam and studySession
 *   - studyFormat is only meaningful for studySession
 *   - locationOrLink is a location for exam and physical studySession,
 *     and a link for deadline and online studySession
 */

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
  endLocal: '',             //optional end time for exam OR studySession
  studyFormat: 'physical',   //physical or online for studySession
  locationOrLink: ''        
})

// Requires: draft is filled in by the form.
// Effects: alerts and returns if any rule fails (#21, #23, #47, #48);
//          otherwise emits 'submit' with the trimmed values.
function submit() {
  //check rules for length. (name < 35 chars), (locationOrLink < 35 chars (for type exam))
  // , (locationOrLink < 100 chars (for type deadline))

  const name = draft.name.trim()
  const locationOrLink = draft.locationOrLink.trim()

  if(!name){
    alert('Name is required')
    return
  }
  if (name.length > 35){
    alert('Name must be 35 characters or less')
    return
  }
  //optional end-time check
  if ((draft.type === 'exam' || draft.type === 'studySession') && draft.endLocal){
    if (Date.parse(draft.endLocal) <= Date.parse(draft.whenLocal)){
      alert('End time must be after start time')
      return
    }
  }
  if (locationOrLink && draft.type === 'exam' && locationOrLink.length > 35){
    alert('Location must be 35 characters or less')
    return
  }
  if (locationOrLink && draft.type === 'deadline' && locationOrLink.length > 2048){
    alert('Link must be 2048 characters or less')
    return
  }

  if (draft.type === 'studySession') {
    if (draft.studyFormat === 'physical') {
      if (!locationOrLink) {
        alert('Location is required for a physical study session')
        return
      }
      if (locationOrLink.length > 35) {
        alert('Location must be 35 characters or less')
        return
      }
    } else if (draft.studyFormat === 'online') {
      if (!locationOrLink) {
        alert('Link is required for an online study session')
        return
      }
      if (locationOrLink.length > 2048) {
        alert('Link must be 2048 characters or less')
        return
      }
    }
  }
  //emits event data to ContributeController
  emit('submit', { ...draft, name, locationOrLink })
}

function cancel() {
  //first reset draft fiels then emit cancel.
  draft.name = ''
  draft.course = ''
  draft.type = 'deadline'
  draft.whenLocal = ''
  draft.endLocal = ''
  draft.studyFormat = 'physical'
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

      <label v-if="draft.type === 'exam' || draft.type === 'studySession'">
        End time (optional)
        <input v-model="draft.endLocal" type="datetime-local" />
      </label>

      <fieldset v-if="draft.type === 'studySession'">
        <legend>Format</legend>
        <label>
          <input v-model="draft.studyFormat" type="radio" value="physical" />
          Physical
        </label>
        <label>
          <input v-model="draft.studyFormat" type="radio" value="online" />
          Online
        </label>
      </fieldset>

      <label>
        Location or link
        <input v-model="draft.locationOrLink"/>
      </label>

      <button type="button" @click="cancel">Cancel</button>
      <button type="submit">Add event</button>
    </form>
  </section>
</template>
