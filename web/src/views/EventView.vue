<script setup>
/**
 * EventView: represents a single interactive event card to be displayed in DayView.
 *
 * Props:
 *   event: object      the data to generate this interactive event card
 *
 * Emits:
 *   mark-done(completed)  requested completed state
 *   vote(vote)         vote: 1 | 0 | -1;
 *                      set the user's vote
 *   delete()           request to delete the event
 */
import { ThumbsUp, ThumbsDown, Trash, ShieldCheck, TriangleAlert } from '@lucide/vue';

const props = defineProps({
  event: {
    type: Object,
    required: true
  }
})

const emit = defineEmits(["mark-done", "vote", "delete"])

const voteStates = {
  NONE: 0,
  ENDORSE: 1,
  DELETE: -1
}

// Interprets input from the toggleable buttons to a single vote
// Requires: param button is either voteButtons.ENDORSE or voteButtons.DELETE
function select(button) {
  // If the selected button is pressed again, clear vote
  if (props.event.myVote === button) {
    emit("vote", voteStates.NONE)
  }
  // Otherwise, accept as is
  else {
    emit("vote", button)
  }
}

const trustedSites = [
  "ubc.ca",
  "ubc.ca1.qualtrics.com",
  "us.prairielearn.com",
  "us.prairietest.com",
  "classroom50.org"
]

// Returns true if the url matches the list of trusted sites (see above); false otherwise
function checkLink(link) {
  console.log(link)
  try { var url = new URL(link) } catch (e) { console.log(e); return false }
  console.log(url)
  if (url.protocol !== "https:") return false
  return trustedSites.some( (p) => (url.hostname === p || url.hostname.endsWith("." + p)))
}

function openLink(link) {
  if (checkLink(link) || confirm("Are you sure you want to follow this link?\n" + link)) {
    window.open(link, '_blank', 'noopener,noreferrer')
  }
}

</script>

<template>
  <article aria-label="Event details">
    <h1>{{ props.event.name }}</h1>
    <p>Course: {{ props.event.course }}</p>
    <p>Type: {{ props.event.type }}</p>

    <template v-if="props.event.type === 'deadline'">
      <p>Due: {{ props.event.typeFields.dueAt }}</p>
      <button v-if="props.event.typeFields.link" type="button" @click="openLink(props.event.typeFields.link)">
        {{ props.event.typeFields.link }}
        <ShieldCheck v-if="checkLink(props.event.typeFields.link)"/>
        <TriangleAlert v-else/>
      </button>

      <button
        type="button"
        @click="emit('mark-done', !props.event.typeFields.completed)"
      >
        {{ props.event.typeFields.completed ? "Done! :)" : "Mark done" }}
      </button>
    </template>

    <template v-else>
      <p>Starts: {{ props.event.typeFields.startAt }}</p>
      <p v-if="props.event.typeFields.endAt">
        Ends: {{ props.event.typeFields.endAt }}
      </p>
      <p v-if="props.event.typeFields.location">
        Location: {{ props.event.typeFields.location}}
      </p>
      <template v-if="props.event.typeFields.locationOrLink">
        <button v-if="props.event.typeFields.format === 'online'" type="button" @click="openLink(props.event.typeFields.locationOrLink)">
          {{ props.event.typeFields.locationOrLink }}
          <ShieldCheck v-if="checkLink(props.event.typeFields.locationOrLink)"/>
          <TriangleAlert v-else/>
        </button>
        <p v-else>
          Location: {{ props.event.typeFields.locationOrLink }}
        </p>
      </template>
    </template>

    <template v-if="props.event.type === 'studySession'">
      <p>{{ props.event.score }} people coming</p>
      <button v-if="!(props.event.mine)"
        type="button"
        :class="{ active: props.event.myVote === voteStates.ENDORSE }"
        @click="select(voteStates.ENDORSE)"
        :aria-pressed="props.event.myVote === voteStates.ENDORSE"
      >
        {{ props.event.myVote === voteStates.ENDORSE ? "Joined" : "Join" }}
      </button>
      <button v-else
        type="button"
        @click="emit('delete')"
      >
        <Trash/>
      </button>
    </template>

    <template v-else>
      <p>Score: {{ props.event.score }}</p>
      <button
        type="button"
        class="vote-button"
        :class="{ active: props.event.myVote === voteStates.ENDORSE }"
        @click="select(voteStates.ENDORSE)"
        :aria-pressed="props.event.myVote === voteStates.ENDORSE"
        aria-label="Endorse Button"
      >
        <ThumbsUp/>
      </button>
      <button
        type="button"
        class="vote-button"
        :class="{ active: props.event.myVote === voteStates.DELETE }"
        @click="select(voteStates.DELETE)"
        :aria-pressed="props.event.myVote === voteStates.DELETE"
        aria-label="Mark for Deletion Button"
      >
        <ThumbsDown/>
      </button>
    </template>
    
  </article>
</template>

<style scoped>
  .vote-button {
    min-width: 40px;
    min-height: 40px;
  }
  .active {
    background-color: firebrick;
  }
</style>