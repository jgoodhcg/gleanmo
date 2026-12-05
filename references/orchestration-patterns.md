# Orchestration patterns

Use this table during scoping under `[BP-WF-OPS]`. Explain which part of the task would benefit and how to check the result.

| Pattern | When to suggest it | How to apply it | Video |
|---|---|---|---|
| Builder and verifier | A change can pass existing tests while missing a user requirement. | Give a fresh, read-only verifier the request, diff, and test results. Ask which requirements the evidence covers. | [1:44](https://www.youtube.com/watch?v=IA6tr2Vq-3s&t=104s) |
| Parallel lanes | Deliverables can proceed independently with an agreed interface. | Give each worker a separate write scope. Define the integration check before work starts. | [2:32](https://www.youtube.com/watch?v=IA6tr2Vq-3s&t=152s) |
| Best of N | A repeatable test or benchmark can rank competing implementations. | Set the metric and attempt budget first. Compare isolated candidates that pass the correctness checks. | [3:45](https://www.youtube.com/watch?v=IA6tr2Vq-3s&t=225s) |
| Council of models | A design decision has competing objectives and no decisive automated check. | Request independent proposals. Evaluate them against the user's criteria with model identities hidden. Explain the choice. | [5:06](https://www.youtube.com/watch?v=IA6tr2Vq-3s&t=306s) |
| Specialist reviewers | One change has distinct risks that need different checks. | Give each read-only reviewer one question. Reconcile the findings and verify the fixes. | [6:57](https://www.youtube.com/watch?v=IA6tr2Vq-3s&t=417s) |
| Verbatim handoff | A worker needs the user's exact wording to preserve a constraint. | Quote the relevant instruction in the handoff. Put the worker's assignment beneath the quotation. | [10:15](https://www.youtube.com/watch?v=IA6tr2Vq-3s&t=615s) |
| Combined review loop | Design comparison, independent verification, and specialist review each justify their cost. | Compare designs, build and verify the chosen design, then run specialist reviews. Agree on a stopping condition. | [11:03](https://www.youtube.com/watch?v=IA6tr2Vq-3s&t=663s) |

The selection criteria and instructions adapt YK Sugi's article and video. Sugi describes the combined loop as his own synthesis. [Sources 29 and 30](sources.md#agent-orchestration) · [Evidence discussed at 11:49](https://www.youtube.com/watch?v=IA6tr2Vq-3s&t=709s)
