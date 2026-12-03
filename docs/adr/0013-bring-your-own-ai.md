# ADR 0013: Bring your own AI

- Status: accepted (the owner asked for it on 3 December 2026; the design choices below were made for him under his standing rule to decide and report)
- Date: 3 December 2026
- Spec: D55, §4.24 (FR-OWN-01 to FR-OWN-13), §6.1, §6.8, §8.4, §9.3, §9.4, §9.8

## Context

Every AI call runs on Claude with the operator's Anthropic key, and the operator pays for it under each person's monthly budget (§6.8). Some people would rather use their own AI: an account they already pay for, a provider they prefer, or an open-weight model they run themselves so their data goes nowhere else. The owner asked for Anthropic, OpenAI, xAI (Grok), Google (Gemini) and self-hosted open-weight models.

The coach leans on tool calling: 39 tools across the assistant, the coach tasks, the interviews and the block draft, plus images for photos and body photos, PDFs for context extraction, and JSON-schema answers for several tasks. Every caller builds Anthropic SDK requests (`MessageCreateParams`, and the beta form in the coach), and the conversation store keeps Anthropic messages exactly as returned (§6.5).

What the providers offer, checked 3 December 2026:

- **Anthropic**: the Messages API, as now.
- **OpenAI**: Chat Completions is still supported, but from GPT-5.4 it won't call tools while reasoning is on. The Responses API is recommended, calls tools with reasoning, and returns encrypted reasoning to pass back when `store` is off.
- **xAI**: the Responses API is recommended and Chat Completions is marked legacy; Grok models call tools, take images and structured outputs, and take a reasoning effort.
- **Google**: Gemini's OpenAI compatibility layer takes Chat Completions with tools, images and `response_format`. Gemini 3 and later need each function call's thought signature passed back, which the layer carries in `extra_content`.
- **Self-hosted**: Ollama, vLLM and LM Studio serve the OpenAI Chat Completions API. Tool calling depends on the model and, for vLLM, the server's tool parser, so it can't be assumed.

## Decisions

1. **Translate at the gateway, keep one coach.** Requests stay in the app's Anthropic form. When a person has a connection, the gateway translates the request to their provider's wire format and the answer back to an Anthropic message. Callers, the agent loops, the conversation store, the tools and the prompts don't change. Three wire formats cover all five: Anthropic Messages (Anthropic), OpenAI Responses (OpenAI, xAI) and OpenAI Chat Completions (Google's compatibility layer, self-hosted and other compatible services). Providers are data in `ai/providers.yml`.
2. **What one AI keeps to itself goes back only to it.** Encrypted reasoning (Responses) and thought signatures (Gemini) are carried in the stored message as redacted thinking blocks tagged with the provider, returned to that provider and dropped for any other, including Claude. So a conversation carries on across a switch.
3. **Three tiers, not a model per task.** Quick, Everyday and Strongest stand in for Haiku, Sonnet and Opus, so each task keeps its tier (§6.2) and escalation still goes up a tier. A model per task is Later.
4. **Check abilities before saving, and route by what a request needs.** A connection's three models are tested for answers, tool use, images and structured answers. A request is matched against its model's abilities. What the model can't do runs on Relentless's AI under the budget (the default) or is turned off, as the person chooses. A failure of the person's own AI is never retried on Relentless's.
5. **Keys under the person's data key.** The account's own data key encrypts the API key and a self-hosted address, under whichever custody the person chose (ADR 0011, §4.23), so no new secret goes into Secret Manager and nothing changes in Cloud Run or Neon. Keys are write-only and erased at once on disconnect.
6. **Self-hosted addresses are guarded.** `https` only, public addresses only, resolved and checked at every call, the connection pinned to the checked address, no redirects, answers capped at 4 MB.
7. **Own AI is free to the operator.** Its calls go in the usage ledger, marked own AI, at A$0, and never count toward the budget. No billing or plan check is built; the Connect tier's pricing is parked.
8. **Behind a switch.** `ownAi.enabled` hides the feature until the screens are done.

## Consequences

- Translation has to keep up with three formats. Snapshot tests of the translated tool definitions and recorded answers from each format keep it honest without calling any provider in CI.
- A weaker model may write weaker coaching. The citation checks, red flags and validation still run, and escalation still goes up a tier, but quality is the person's choice.
- The health data a person's AI sees leaves Relentless's agreement with Anthropic. The `own_ai` consent names the provider and says so.
- Answers from other providers arrive whole until streaming is translated too (FR-OWN-12).
