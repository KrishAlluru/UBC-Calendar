<script setup>

import { ref, onMounted, computed } from 'vue'
import MonthView from './views/MonthView.vue'

const health = ref('checking...')
// const courses = ref([])
// const events = ref([])

onMounted(async () => {
  try {
    const healthResponse = await fetch('/api/health')
    health.value = healthResponse.ok ? await healthResponse.text() : `error ${healthResponse.status}`

    // GET courses and events
  } catch {
    health.value = 'server unreachable'
  }
})

// API pathways aren't configured yet, so dummy courses and events lists are used for visual verification
const courses = [
  "CPEN281",
  "CPEN221",
  "CPEN211",
  "MATH253",
  "MATH220"
]
const events = [
  {
    id: 3,
    course: "MATH253",
    name: "Study Session",
    type: "studySession",
    mine: false,
    myVote: 1,
    score: 7,
    typeFields: {
      startAt: "2026-11-18T23:00:00Z",
      endAt: "2026-11-19T02:00:00Z",
      format: "inPerson",
      locationOrLink: "IKB Floor 3 Collab. zone"
    }
  },
  {
    id: 0,
    course: "MATH220",
    name: "Homework 9",
    type: "deadline",
    myVote: 1,
    score: 10,
    typeFields: {
      dueAt: "2026-11-23T06:59:00Z",
      completed: true
    }
  },
  {
    id: 1,
    course: "CPEN211",
    name: "Lab 10",
    type: "deadline",
    myVote: -1,
    score: 69,
    typeFields: {
      dueAt: "2026-11-24T06:59:00Z",
      link: "https://canvas.ubc.ca"
    }
  },
  {
    id: 4,
    course: "CPEN211",
    name: "Study for Quiz 5",
    type: "studySession",
    score: -1000,
    typeFields: {
      startAt: "2026-11-27T21:00:00Z",
      endAt: "2026-11-27T23:30:00Z",
      format: "online",
      locationOrLink: "https://zoom.us"
    }
  },
  {
    id: 2,
    course: "CPEN211",
    name: "Quiz 5",
    type: "exam",
    score: 9,
    typeFields: {
      startAt: "2026-11-28T00:00:00Z",
      endAt: "2026-11-28T00:50:00Z",
      location: "SWNG 121/122"
    }
  },
]

// Returns local "YYYY-MM-DD" from UTC "YYYY-MM-DDTHH-MM-SSZ"
function getLocalDate(utcStr) {
  const date = new Date(utcStr)
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')

  return `${year}-${month}-${day}`
}
// Returns local "HH:MM" from UTC "YYYY-MM-DDTHH-MM-SSZ"
function getLocalTime(utcStr) {
  const date = new Date(utcStr)
  const hours = String(date.getHours()).padStart(2, '0')
  const minutes = String(date.getMinutes()).padStart(2, '0')

  return `${hours}:${minutes}`
}

// Converts events' dates and times from UTC to local and sets up events' fields to work with fullcalendar
const formattedEvents = computed(() => (
  events.map((e) => {
    if (e.type === "deadline") return {
      ...e,
      title: e.name,
      date: getLocalDate(e.typeFields.dueAt),
      typeFields: {
        ...e.typeFields,
        dueAt: getLocalTime(e.typeFields.dueAt)
      }
    }
    else return {
      ...e,
      title: e.name,
      date: getLocalDate(e.typeFields.startAt),
      typeFields: {
        ...e.typeFields,
        ...("endAt" in e.typeFields && { endAt: getLocalTime(e.typeFields.endAt) }),
        startAt: getLocalTime(e.typeFields.startAt),
      }
    }
  })
))

</script>

<template>
  <MonthView
    :courses="courses"
    :events="formattedEvents"
  />

  <p>Server health: {{ health }}</p>
</template>
