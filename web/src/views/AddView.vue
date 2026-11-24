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

import { reactive, watch } from 'vue'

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

// A location/link typed for one type or format doesn't apply to another.
watch(() => [draft.type, draft.studyFormat], () => {
  draft.locationOrLink = ''
})

// Requires: draft is filled in by the form.
// Effects: alerts and returns if any rule fails (#21, #23, #47, #48);
//          otherwise emits 'submit' with the trimmed values.
function submit() {
  //check rules for length. (name < 35 chars), (locationOrLink < 35 chars (for type exam))
  // , (locationOrLink < 2048 chars (for type deadline))

  const name = draft.name.trim()
  const locationOrLink = draft.locationOrLink.trim()

  if (!name) {
    alert('Name is required')
    return
  }
  if (name.length > 35) {
    alert('Name must be 35 characters or less')
    return
  }

  if ((draft.type === 'exam' || draft.type === 'studySession') && draft.endLocal) {
    if (Date.parse(draft.endLocal) <= Date.parse(draft.whenLocal)) {
      alert('End time must be after start time')
      return
    }
  }

  // Exam location (optional)
  if (draft.type === 'exam' && locationOrLink.length > 35) {
    alert('Location must be 35 characters or less')
    return
  }

  // Deadline link (optional)
  if (draft.type === 'deadline' && locationOrLink) {
    if (locationOrLink.length > 2048) {
      alert('Link must be 2048 characters or less')
      return
    }
    if (!isValidUrl(locationOrLink)) {
      alert('Link must be a valid http:// or https:// URL')
      return
    }
  }

  if (draft.type === 'studySession') {
    if (!locationOrLink) {
      alert(draft.studyFormat === 'physical'
        ? 'Location is required for a physical study session'
        : 'Link is required for an online study session')
      return
    }
    if (draft.studyFormat === 'physical' && locationOrLink.length > 35) {
      alert('Location must be 35 characters or less')
      return
    }
    if (draft.studyFormat === 'online') {
      if (locationOrLink.length > 2048) {
        alert('Link must be 2048 characters or less')
        return
      }
      if (!isValidUrl(locationOrLink)) {
        alert('Link must be a valid http:// or https:// URL')
        return
      }
    }
  }

  // Only send fields that apply to this type
  const payload = {
    name,
    course: draft.course,
    type: draft.type,
    whenLocal: draft.whenLocal
  }
  if (draft.type !== 'deadline' && draft.endLocal) payload.endLocal = draft.endLocal
  if (draft.type === 'studySession') payload.studyFormat = draft.studyFormat
  if (locationOrLink) payload.locationOrLink = locationOrLink

  emit('submit', payload)
}

//checks for valid urls in online study sessions and deadlines
function isValidUrl(s) {
  try {
    const u = new URL(s)
    return u.protocol === 'http:' || u.protocol === 'https:'
  } catch {
    return false
  }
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

//40px requirement
<style scoped>
input, select, button {
  min-height: 40px;
}
</style>
