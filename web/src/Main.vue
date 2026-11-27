<script setup>
// owns the app state and every request to /api; the views only display props and emit events
import { ref, computed, onMounted } from 'vue'
import MonthView from './views/MonthView.vue'
import DayView from './views/DayView.vue'
import FilterView from './views/FilterView.vue'
import AddView from './views/AddView.vue'

const courses = ref([])
const selectedCourses = ref([])
const events = ref([])
const month = ref(firstOfMonth(new Date()))
const openDay = ref(null)
const filterOpen = ref(false)
const addOpen = ref(false)
// the event AddView is modifying, or null while it adds a new one
const editing = ref(null)

async function request(method, path, body) {
  const response = await fetch(`/api${path}`, {
    method,
    headers: {
      Accept: 'application/json',
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' })
    },
    body: body === undefined ? undefined : JSON.stringify(body)
  })
  const data = await response.json().catch(() => ({}))
  if (!response.ok) {
    const error = new Error(`${method} ${path} failed with ${response.status}: ${data.reason ?? ''}`)
    error.status = response.status
    error.reason = data.reason
    throw error
  }
  return data
}

// the server's reason for a 400 is written for people, so it can be shown as is
function report(error) {
  console.error(error)
  if (error.status === 400) {
    alert(error.reason ?? 'That request was not valid')
  } else if (error.status === 429) {
    alert('You have added too many events recently. Please wait a few minutes and try again.')
  } else if (error.status === 403) {
    alert('Only the person who created this study session can change or delete it')
  } else if (error.status === 410 || error.status === 404) {
    alert('That event no longer exists')
    loadEvents().catch(console.error)
  } else {
    alert('Something went wrong. Please try again.')
  }
}

async function loadCourses() {
  courses.value = (await request('GET', '/courses')).courses
}

async function loadEvents() {
  // one extra day on each side because the server's days are utc and the grid's are local
  const params = new URLSearchParams({
    after: isoDate(addDays(month.value, -1)),
    before: isoDate(addDays(lastOfMonth(month.value), 2))
  })
  if (selectedCourses.value.length > 0) {
    params.set('course', selectedCourses.value.join(','))
  }
  events.value = (await request('GET', `/events?${params}`)).events
}

async function addEvent(draft) {
  try {
    await request('POST', '/events', { event: toApiEvent(draft) })
  } catch (error) {
    report(error)
    return
  }
  closeAdd()
  await loadEvents()
}

// the server marks the original deadline or exam for deletion itself, so one request is enough
async function updateEvent(id, draft) {
  try {
    await request('PATCH', `/events/${id}`, { event: toApiEvent(draft) })
  } catch (error) {
    report(error)
    return
  }
  closeAdd()
  await loadEvents()
}

async function deleteEvent(id) {
  const event = findEvent(id)
  if (!event || !canDelete(event) || !confirm(`Delete "${event.name}"?`)) {
    return
  }
  try {
    await request('DELETE', `/events/${id}`)
  } catch (error) {
    report(error)
    return
  }
  await loadEvents()
}

function startAdd() {
  editing.value = null
  addOpen.value = true
}

function startModify(id) {
  const event = findEvent(id)
  if (!event || !canModify(event)) {
    return
  }
  editing.value = event
  addOpen.value = true
}

function closeAdd() {
  addOpen.value = false
  editing.value = null
}

function submitDraft(draft) {
  return editing.value ? updateEvent(editing.value.id, draft) : addEvent(draft)
}

// any user may correct a deadline or exam (#19); only the creator may change a study session (#20)
function canModify(event) {
  return event.type !== 'studySession' || event.mine
}

function canDelete(event) {
  return event.type === 'studySession' && event.mine
}

function findEvent(id) {
  return events.value.find((e) => e.id === id)
}

async function vote(id, value) {
  try {
    await request('POST', `/events/${id}/vote`, { vote: value })
  } catch (error) {
    report(error)
    return
  }
  await loadEvents()
}

// turns an AddView draft, whose times are local datetime-local strings, into the event
// shape in docs/API.md
function toApiEvent(draft) {
  const start = utc(draft.whenLocal)
  const end = draft.endLocal ? utc(draft.endLocal) : null
  const locationOrLink = draft.locationOrLink ? draft.locationOrLink : null
  let typeFields
  if (draft.type === 'deadline') {
    typeFields = { dueAt: start, link: locationOrLink }
  } else if (draft.type === 'exam') {
    typeFields = { startAt: start, endAt: end, location: locationOrLink }
  } else {
    typeFields = {
      startAt: start,
      endAt: end,
      format: draft.studyFormat === 'online' ? 'online' : 'inPerson',
      locationOrLink
    }
  }
  return { name: draft.name, course: draft.course, type: draft.type, typeFields }
}

function utc(localDateTime) {
  return localDateTime ? new Date(localDateTime).toISOString() : null
}

function applyFilters(chosen) {
  selectedCourses.value = chosen
  filterOpen.value = false
  loadEvents().catch(console.error)
}

const monthLabel = computed(() =>
  month.value.toLocaleDateString(undefined, { month: 'long', year: 'numeric', timeZone: 'UTC' })
)

const days = computed(() => {
  const result = []
  for (let d = 1; d <= lastOfMonth(month.value).getUTCDate(); d++) {
    const date = isoDate(new Date(Date.UTC(month.value.getUTCFullYear(), month.value.getUTCMonth(), d)))
    result.push({ date, label: String(d), events: events.value.filter((e) => eventDate(e) === date) })
  }
  return result
})

const openDayEvents = computed(() => days.value.find((day) => day.date === openDay.value)?.events ?? [])

// the day the event falls on in the device's time zone
function eventDate(event) {
  const time = new Date(event.typeFields.dueAt ?? event.typeFields.startAt)
  const pad = (n) => String(n).padStart(2, '0')
  return `${time.getFullYear()}-${pad(time.getMonth() + 1)}-${pad(time.getDate())}`
}

function addDays(date, days) {
  return new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth(), date.getUTCDate() + days))
}

function firstOfMonth(date) {
  return new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth(), 1))
}

function lastOfMonth(date) {
  return new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth() + 1, 0))
}

function isoDate(date) {
  return date.toISOString().slice(0, 10)
}

onMounted(() => {
  loadCourses().catch(console.error)
  loadEvents().catch(console.error)
})
</script>

<template>
  <MonthView
    :month-label="monthLabel"
    :days="days"
    @select-day="(date) => (openDay = date)"
    @select-filter="filterOpen = true"
    @select-add="startAdd"
  />
  <DayView
    v-if="openDay"
    :date="openDay"
    :events="openDayEvents"
    @close="openDay = null"
    @endorse="(id) => vote(id, 1)"
    @mark-delete="(id) => vote(id, -1)"
    @modify="startModify"
    @delete="deleteEvent"
  />
  <FilterView
    v-if="filterOpen"
    :courses="courses"
    :selected-courses="selectedCourses"
    @apply-filters="applyFilters"
    @cancel="filterOpen = false"
  />
  <AddView
    v-if="addOpen"
    :courses="courses"
    @submit="(draft) => submitDraft(draft).catch(report)"
    @cancel="closeAdd"
  />
</template>
