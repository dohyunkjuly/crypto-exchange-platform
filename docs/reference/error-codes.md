# Error codes

Each app owns its codes, in `common/errors/*ErrorCode.java`. spot-open-api's are a public
promise; web-bff's and admin-bff's are internal. **Never renumber a spot-open-api code once it
is live, and never share an enum between apps.**

Five digits. The first three say where it came from:

| Block | Meaning | Used by |
|---|---|---|
| 100xx | the request itself: validation, a body that is not JSON, an unknown path or verb, the rate limit; `10099` is the catch-all, a bug and not a user mistake | every app |
| 101xx | API key, signature, timestamp, IP allowlist, key permission | spot-open-api |
| 102xx | the trading gate: KYC, second factor, email, frozen, cannot trade | spot-open-api, web-bff |
| 103xx | login, session, password, authenticator, the customer's own API keys | web-bff |
| 104xx | staff login, roles, the fresh authenticator code | admin-bff |
| 105xx | staff acting on a customer | admin-bff |
| 110xx | sub-accounts | spot-open-api, web-bff |
| 120xx | wallet | all three |
| 130xx | fee levels and overrides | admin-bff |
| 200xx | spot orders: placing | spot-open-api, web-bff |
| 204xx | spot orders: cancelling | spot-open-api, web-bff |
| 205xx | spot orders: amending | spot-open-api, web-bff |
| 206xx | spot orders: reading | all three |
| 207xx | listing and changing a market | admin-bff |
| 300xx | spot market data over REST | spot-open-api, web-bff |
| 400xx | copy trading | web-bff, admin-bff |
| 700xx | WebSocket, a transport with no status line; `70099` is its catch-all | both sockets |

A second product gets blocks of its own and leaves these alone: the 500s are kept for futures.

Where a domain exception means the same thing in two apps they use the same number by
convention (`ORDER_NOT_FOUND` is 20601 in all three). That is a courtesy to whoever reads two
logs, not a shared enum.

**A shared service owns no code.** `libs/domain/*` throws plain unchecked exceptions
(`OrderNotFoundException`), and each app's `OrderExceptionAdvice` maps them to its own codes by
type. Returning a sealed result type instead was tried and reverted. Two copies of a security
rule drift apart; two copies of a mapping table do not, and a test in each app checks every
handled exception has a code.

Request fields that need their own code (`side`, `orderType`, `timeInForce`,
`selfTradePreventionMode`) are bound as strings and parsed by `OrderRequestFields`, because
Jackson's own failure is one generic error for all of them. Anything else unreadable is `10000`
from the shared handler; a bug is `10099` and a logged stack trace.

Changed a spot-open-api code, endpoint, field or channel? Update `api-docs/` in the same commit.
Nothing checks this automatically.
