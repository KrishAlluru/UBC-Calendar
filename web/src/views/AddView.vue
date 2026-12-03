<script setup>
/**
 * AddView: form for proposing a new event.
 *
 * Props:
 *   courses: string[]  valid course codes to choose from
 *   date: string|null  'YYYY-MM-DD' to start the form on, such as the DayView it was opened from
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

import { computed, reactive, watch } from 'vue'

const props = defineProps({
  // The parent supplies the valid course choices.
  courses: {
    type: Array,
    default: () => []
  },
  date: {
    type: String,
    default: null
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

// Whether the "Location or link" field is a link for the chosen type and format.
// Deadlines and online sessions take a link; exams and physical sessions take a
// plain location such as "Hebb 110", which is never checked as a link.
const wantsLink = computed(() =>
  draft.type === 'deadline' ||
  (draft.type === 'studySession' && draft.studyFormat === 'online'))

const fieldLabel = computed(() => {
  if (draft.type === 'deadline') return 'Link (optional)'
  if (draft.type === 'exam') return 'Location (optional)'
  return wantsLink.value ? 'Link' : 'Location'
})

const fieldPlaceholder = computed(() =>
  wantsLink.value ? 'canvas.ubc.ca/courses/…' : 'Hebb 110')

// a deadline with no time yet is due at 23:59, which the browser shows as 11:59 PM on a
// 12-hour clock. The combined field holds a date and time as one value, so it can't have a
// time without a date: it starts on the day the form was opened from, or today
watch(() => draft.type, (type) => {
  if (type === 'deadline' && !draft.whenLocal) {
    draft.whenLocal = `${props.date ?? today()}T23:59`
  }
}, { immediate: true })

// returns today as 'YYYY-MM-DD' in local time
function today() {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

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
  let locationOrLink = draft.locationOrLink.trim()
  // "canvas.ubc.ca/x" is a link without its https://, so add it instead of alerting
  if (wantsLink.value && locationOrLink) locationOrLink = withScheme(locationOrLink)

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
      alert('This needs a web link, like canvas.ubc.ca/courses/123. A room or place goes on an exam or physical study session.')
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
        alert('An online session needs a web link, like zoom.us/j/123. For a room, choose Physical.')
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

// Returns s with https:// in front when it has no scheme (no "://"), else s unchanged.
function withScheme(s) {
  return s.includes('://') ? s : 'https://' + s
}

//checks for valid urls in online study sessions and deadlines
function isValidUrl(s) {
  try {
    const u = new URL(s)
    // a real link has a dotted domain, so a typo like "hebb" (made "https://hebb") is refused
    return (u.protocol === 'http:' || u.protocol === 'https:') && u.hostname.includes('.')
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
        {{ fieldLabel }}
        <input v-model="draft.locationOrLink" :placeholder="fieldPlaceholder"/>
      </label>

      <button type="button" @click="cancel">Cancel</button>
      <button type="submit">Add event</button>
    </form>
  </section>
</template>

<style scoped>
section {
  padding: 20px 24px;
  color: var(--app-fg);
  box-shadow: var(--app-shadow);
}

h1 {
  margin: 0 0 16px;
  padding-bottom: 12px;
  border-bottom: var(--app-line) solid var(--app-border);
  font-size: var(--app-text-title);
  font-weight: var(--app-weight-strong);
  line-height: 1.3;
  color: var(--app-fg);
}

form {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

label {
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: var(--app-text-sub);
  font-weight: var(--app-weight-strong);
  color: var(--app-fg-soft);
}

input,
select {
  min-height: 40px;
  padding: 8px 12px;
  border-radius: var(--app-radius-sm);
  border: var(--app-line) solid var(--app-border-strong);
  background: var(--app-bg);
  color: var(--app-fg);
  font-size: var(--app-text-body);
  font-weight: var(--app-weight);
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}

input:focus,
select:focus {
  outline: none;
  border-color: var(--app-primary);
  box-shadow: 0 0 0 3px var(--app-ring);
}

fieldset {
  margin: 2px 0;
  padding: 12px 14px;
  background: var(--app-bg);
  border: var(--app-line) solid var(--app-border);
  border-left: var(--app-stripe);
  border-radius: var(--app-radius);
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
}

legend {
  padding: 0 6px;
  font-size: var(--app-text-sub);
  font-weight: var(--app-weight-strong);
  color: var(--app-primary);
}

fieldset label {
  flex-direction: row;
  align-items: center;
  gap: 8px;
  min-height: 40px;
  font-weight: var(--app-weight);
  color: var(--app-fg-soft);
  cursor: pointer;
}

input[type='radio'] {
  width: 18px;
  height: 18px;
  min-height: 18px;
  margin: 0;
  accent-color: var(--app-primary);
  cursor: pointer;
}

button {
  min-width: 64px;
  min-height: 40px;
  padding: 0 16px;
  border-radius: var(--app-radius-sm);
  border: var(--app-line) solid var(--app-border-strong);
  background: var(--app-bg);
  color: var(--app-fg-soft);
  font-size: var(--app-text-sub);
  font-weight: var(--app-weight-strong);
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease, color 0.15s ease;
}

button:hover {
  background: var(--app-hover);
  border-color: var(--app-border-hover);
}

button[type='submit'] {
  background: var(--app-primary);
  border-color: var(--app-primary);
  color: var(--app-bg);
}

button[type='submit']:hover {
  background: var(--app-primary-over);
  border-color: var(--app-primary-over);
}
</style>
