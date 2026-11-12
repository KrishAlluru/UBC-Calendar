# MILESTONE 2 - Feedback

*Please review this feedback file carefully and in its entirety. Failure to do so and act on feedback may lead to penalties or lower grades on future Milestones. If any feedback here is unclear to you or you do not understand how to act on it, it is your responsibility to reach out over Piazza to inform yourselves.*

**Repo at Grading Commit**: https://github.com/CPEN-221-2026/cpen-221-2026-project-group-1/tree/7de57a23a630b74cee90a11ecf68c834582e642e

**Team Number**: 1

**Git Commit Hash Graded**: `7de57a23a630b74cee90a11ecf68c834582e642e`

**Base Grade**: 3.338 / 4

**Penalty**: 0

**Final Grade**: 3.338 / 4

## Submission Checks

**Grading Commit Before Deadline**: Yes

**Major Concerns**: No

## Part 1: Requirements (10 Points, scaled to 2 towards the base grade)

### 1. Requirement Quality (8 Points)

- 1.1 Natural language (1 Point): Requirements are written in natural language.
- 1.2 Atomicity (1 Point): Each requirement states a single fact.
- 1.3 Precision (1 Point): Requirements are unambiguous and precise.
- 1.4 Verifiability (1 Point): Requirements can be checked against the implementation.
- 1.5 Consistency (1 Point): Requirements do not conflict.
- 1.6 Design coverage (3 Points): The set of requirements covers the design specification as a whole, including its specified interactions and functionality.

**Score**: 7 / 8

- A few requirements aren't clear on *how* (ex. how does a user navigate somewhere? A button? Tabs? etc.)

### 2. Requirement Organization and Design Context (2 Points)

- 2.1 Related groups (1 Point): Requirements are organized into sections of related requirements.
- 2.2 Understandable in design context (1 Point): The organization makes it easy to identify which part of the design the requirements concern.

**Score**: 2 / 2

No additional comments.

## Part 2: Architecture (13 Points, scaled to 2 towards the base grade)

### 3. Component Descriptions (7 Points)

- 3.1 Component coverage (3 Points): The architecture describes all models, controllers, and views the team plans to build.
- 3.2 Responsibilities (1 Point): Each component's responsibility is described.
- 3.3 Placement (1 Point): Each component is identified as client-side, server-side, or both.
- 3.4 Communication partners (1 Point): Each component identifies which other components it communicates with.
- 3.5 Communication details (1 Point): Each component describes precisely what is communicated.

**Score**: 5 / 7

- The view responsibilities could have a little more detail, but the others are pretyy good.
- All the controllers are on the server, but its likely some user interaction with the data will somehow work through a client-side controller.
- Is one server-side model enough to store all the information? What about user-specific information, such as which courses they're enrolled in versus storing the information for all the courses collectively? Those seem like they should be different models.

### 4. Component Stubs (6 Points)

- 4.1 Stub coverage (3 Points): Source-file stubs represent all components described in the architecture, including their planned functionality.
- 4.2 Component identity (1 Point): Each stub has a recognizable component name and source file.
- 4.3 Function declarations (1 Point): Stubs declare the functions that other components can call, including arguments and return information where the language permits.
- 4.4 Function specifications (1 Point): The functions' preconditions, postconditions, and request/response contracts are specified.

**Score**: 5 / 6

- Function stubs exist, but without specifications that include pre/post conditions.

## General Feedback

No additional comments.

