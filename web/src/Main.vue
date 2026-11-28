<script setup>
// owns the app state and every request to /api; the views only display props and emit events
import { ref, computed, onMounted, onBeforeUnmount } from 'vue'
import MonthView from './views/MonthView.vue'

const ALL_TYPES = ['deadline', 'exam', 'studySession']
const DAY_MS = 86_400_000
// how often the calendar re-fetches events so other people's changes show up
const POLL_MS = 30_000
const FILTERS_STORAGE_KEY = 'cpen221-calendar-filters'
const COMPLETED_EVENTS_STORAGE_KEY = 'cpen221-calendar-completed-events'

function readFilters() {
  const defaults = {
    selectedCourses: [],
    selectedTypes: [...ALL_TYPES],
    showCompleted: true
  }
  try {
    const stored = localStorage.getItem(FILTERS_STORAGE_KEY)
    if (stored === null) {
      return defaults
    }
    const filters = JSON.parse(stored)
    if (
      !Array.isArray(filters.selectedCourses) ||
      !filters.selectedCourses.every((course) => typeof course === 'string') ||
      !Array.isArray(filters.selectedTypes) ||
      !filters.selectedTypes.every((type) => ALL_TYPES.includes(type)) ||
      typeof filters.showCompleted !== 'boolean'
    ) {
      throw new Error('Saved calendar filters have an invalid format')
    }
    return filters
  } catch (error) {
    console.error('Unable to load saved calendar filters', error)
    return defaults
  }
}

function readCompletedEventIds() {
  try {
    const stored = localStorage.getItem(COMPLETED_EVENTS_STORAGE_KEY)
    if (stored === null) {
      return new Set()
    }
    const ids = JSON.parse(stored)
    if (!Array.isArray(ids) || !ids.every((id) => Number.isInteger(id) && id > 0)) {
      throw new Error('Saved completed events have an invalid format')
    }
    return new Set(ids)
  } catch (error) {
    console.error('Unable to load saved completed events', error)
    return new Set()
  }
}

function saveToStorage(key, value) {
  try {
    localStorage.setItem(key, JSON.stringify(value))
  } catch (error) {
    console.error(`Unable to save calendar data (${key})`, error)
  }
}

const courses = ref([])
const filters = readFilters()
const selectedCourses = ref(filters.selectedCourses)
const selectedTypes = ref(filters.selectedTypes)
const showCompleted = ref(filters.showCompleted)
const completedEventIds = ref(readCompletedEventIds())
const events = ref([])
// the local days the calendar shows, { start, end } with end exclusive, set by MonthView
const range = ref(null)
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
    alert(error.reason ?? 'You have added too many events recently. Please wait a few minutes and try again.')
  } else if (error.status === 403) {
    alert(error.reason ?? 'Only the person who created this study session can change or delete it')
  } else if (error.status === 410 || error.status === 404) {
    alert(error.reason ?? 'That event no longer exists')
    loadEvents().catch(console.error)
  } else {
    alert('Something went wrong. Please try again.')
  }
}

async function loadCourses() {
  courses.value = (await request('GET', '/courses')).courses
}

// counts loadEvents calls, so an older response that arrives late can't overwrite a newer one
let latestLoad = 0
// how many loadEvents requests are waiting on the server; the poll skips a tick while any are
let inFlight = 0

async function loadEvents() {
  const thisLoad = ++latestLoad
  if (!range.value || selectedTypes.value.length === 0) {
    events.value = []
    return
  }
  // one extra day on each side because the server's days are utc and the calendar's are local
  const params = new URLSearchParams({
    after: isoDate(new Date(range.value.start.getTime() - DAY_MS)),
    before: isoDate(new Date(range.value.end.getTime() + DAY_MS))
  })
  if (selectedCourses.value.length > 0) {
    params.set('course', selectedCourses.value.join(','))
  }
  if (selectedTypes.value.length < ALL_TYPES.length) {
    params.set('type', selectedTypes.value.join(','))
  }
  inFlight++
  try {
    const loaded = (await request('GET', `/events?${params}`)).events
    if (thisLoad === latestLoad) {
      events.value = loaded
    }
  } finally {
    inFlight--
  }
}

// Effects: re-fetches the visible month unless the tab is hidden or a load is already
// running. Only the events list changes, so open panels and half-written forms stay as
// they are. A failed poll is only logged; the next tick tries again.
function poll() {
  if (document.visibilityState === 'hidden' || inFlight > 0) {
    return
  }
  loadEvents().catch(console.error)
}

let pollTimer = null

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
  selectedCourses.value = chosen.courses
  selectedTypes.value = chosen.types
  showCompleted.value = chosen.showCompleted
  saveToStorage(FILTERS_STORAGE_KEY, {
    selectedCourses: selectedCourses.value,
    selectedTypes: selectedTypes.value,
    showCompleted: showCompleted.value
  })
  loadEvents().catch(console.error)
}

function markDone(id, completedState) {
  const completed = new Set(completedEventIds.value)
  if (completedState) {
    completed.add(id)
  } else {
    completed.delete(id)
  }
  completedEventIds.value = completed
  saveToStorage(COMPLETED_EVENTS_STORAGE_KEY, [...completed])
}

function changeRange(newRange) {
  range.value = newRange
  loadEvents().catch(console.error)
}

// fullcalendar needs a title and a local date; the times are shown as local HH:MM
const calendarEvents = computed(() => events.value.map((e) => {
  const fields = { ...e.typeFields }
  fields.completed = completedEventIds.value.has(e.id)
  for (const key of ['dueAt', 'startAt', 'endAt']) {
    if (fields[key]) {
      fields[key] = localTime(fields[key])
    }
  }
  return { ...e, title: e.name, date: localDate(e.typeFields.dueAt ?? e.typeFields.startAt), typeFields: fields }
}).filter((e) => showCompleted.value || !e.typeFields.completed))

function localDate(utcTime) {
  const time = new Date(utcTime)
  return `${time.getFullYear()}-${pad(time.getMonth() + 1)}-${pad(time.getDate())}`
}

function localTime(utcTime) {
  const time = new Date(utcTime)
  return `${pad(time.getHours())}:${pad(time.getMinutes())}`
}

function pad(n) {
  return String(n).padStart(2, '0')
}

function isoDate(date) {
  return date.toISOString().slice(0, 10)
}

onMounted(() => {
  loadCourses().catch(console.error)
  pollTimer = setInterval(poll, POLL_MS)
  // catch up straight away when the user comes back to the tab
  document.addEventListener('visibilitychange', poll)
})

onBeforeUnmount(() => {
  clearInterval(pollTimer)
  document.removeEventListener('visibilitychange', poll)
})
</script>

<template>
  <MonthView
    :courses="courses"
    :events="calendarEvents"
    :selected-courses="selectedCourses"
    :selected-types="selectedTypes"
    :show-completed="showCompleted"
    :add-open="addOpen"
    @range-change="changeRange"
    @apply-filters="applyFilters"
    @mark-done="markDone"
    @select-add="startAdd"
    @close-add="closeAdd"
    @submit="(draft) => submitDraft(draft).catch(report)"
    @vote="({ eventId, vote: v }) => vote(eventId, v)"
    @modify="startModify"
    @delete="deleteEvent"
  />
</template>
