# API design — Storefront phase 4: customer account (app)

**Ticket:** [backlog/0012-storefront-phase4-customer-account.md](../../backlog/0012-storefront-phase4-customer-account.md) · **Use cases:** [use-case.md](use-case.md) · **Tier:** Full · **Date:** 2026-12-20
**Compatibility:** new (draft contract; the app's own adapter interface that the real backend must later satisfy). Nothing here is BREAKING for existing screens: `Session`, `User` and `SignInInput` changed shape versus 0010, accepted by the PM as draft-only (see Compatibility).

## Overview
The app defines the interface the account screens call: async functions exported from `frontend/src/lib/api/index.ts` and implemented against browser storage in `lib/api/identity.ts`. A real backend replaces the implementation; screens do not change. Serves UC-1 (`signIn`), UC-2 (`signUp`), UC-3 (`getProfile`, `getSession`), UC-4 (`updateProfile`), UC-5 (address functions from 0010), UC-6 (`getSession`, guards), UC-7 (`signOut`, expiry). The same functions are the HTTP candidates for the backend contract (suggested mapping at the end of Endpoints).

## Endpoints / operations

All operations are `async`. Failures are thrown as `ApiError` carrying `{ code, message, details }` (see Error model). Authenticated operations throw `UNAUTHENTICATED` when there is no valid session.

### `signUp(input: SignUpInput): Promise<Session>`
- **Purpose:** create a `CUSTOMER` account and sign it in.
- **Auth:** none.
- **Request:** `{ name, email, phone, password }`. Rules (pure functions in `accountRules.ts`): name 2–60 chars, letters/marks/space/`.'-`, whitespace collapsed; email matches `x@y.zz`, ≤ 254, lower-cased; phone normalised (`+84`/`84` prefix → `0`, spaces/dots/dashes dropped) and 10 digits starting with 0; password 8–64 chars with ≥ 1 letter and ≥ 1 digit, not trimmed.
- **Response:** `Session`. Errors: `VALIDATION_FAILED` (`details.fields` per field name/email/phone/password), `EMAIL_TAKEN`, `PHONE_TAKEN` (`details.fields` carries the message for the taken field(s); email is checked first).
- **Side effects:** new id `uNNN`, random 16-byte salt, stores `passwordSalt` + `passwordHash` = hex SHA-256 of `salt:password`; empty address book; session issued. Not idempotent. Confirm-password and terms are form-only rules (`validateSignUpForm`).

### `signIn(input: SignInInput): Promise<Session>`
- **Request:** `{ identifier, password }`; `identifier` is read as an email when it contains `@` (trimmed, lower-cased), otherwise as a phone (normalised as above).
- **Response:** `Session`. Error: `INVALID_CREDENTIALS` for unknown account **and** wrong password, same message "Email/số điện thoại hoặc mật khẩu không đúng." (an unknown account is hashed against a dummy salt; digests compared in constant time).
- **Side effects:** replaces any stored session. No attempt limiting.

### `signOut(): Promise<void>`
Clears the session. Never touches the cart or orders. No error.

### `getSession(): Promise<Session | null>`
The current session or `null` (none, expired, user missing, or stored without `expiresAt`). Synchronous twins for hooks: `peekSession()`, `peekUser()`, `peekAddresses()`.

### `getProfile(): Promise<User>`
The signed-in user's profile, never credentials. Error: `UNAUTHENTICATED`.

### `updateProfile(input: UpdateProfileInput): Promise<User>`
- **Request:** `{ name, phone, gender?, birthDate? }`; gender `MALE | FEMALE | OTHER`; `birthDate` `yyyy-mm-dd`, a real date, not before 1900, not after today (Vietnam date). Empty/absent gender or birthDate clears the stored value. Email is not part of the input (read-only until verification exists).
- **Response:** updated `User`. Errors: `UNAUTHENTICATED`, `VALIDATION_FAILED` (`details.fields`), `PHONE_TAKEN` (another account owns the phone; the owner's own phone is fine).

### Address book (introduced in 0010, reused unchanged by the account page)
`listAddresses(): Promise<Address[]>` (default first, then oldest) · `createAddress(input: AddressInput)` · `updateAddress(id, input)` · `deleteAddress(id)` · `setDefaultAddress(id): Promise<Address[]>`.
Rules: validation by `validateAddressInput` (phone pattern, tỉnh → quận → phường from the geo dataset) → `VALIDATION_FAILED` with `details.fields`; the first address is the default automatically; marking one default demotes the other; an existing default cannot be un-defaulted by an update; deleting the default promotes the oldest remaining; the last address may be deleted. Unknown id → `INVALID_ADDRESS`. All require a session (`UNAUTHENTICATED`).

### Types (`lib/models/identity.ts`)
```ts
type Role = "CUSTOMER" | "ADMIN";
type Gender = "MALE" | "FEMALE" | "OTHER";
interface Session { userId: string; name: string; role: Role; expiresAt: number /* epoch ms */ }
interface User { id; name; email; phone /* 10 digits, 0… */; gender?; birthDate? /* yyyy-mm-dd */; role: Role; createdAt /* ISO */ }
interface SignUpInput { name; email; phone; password }
interface SignInInput { identifier: string; password: string }
interface UpdateProfileInput { name; phone; gender?; birthDate? }
```

### Client-side contract helpers
- `safeNextPath(next, fallback)` — accepts only a path starting with `/`, not `//`, no `\` or control characters, not `/dang-nhap` or `/dang-ky`; otherwise returns the fallback (`/tai-khoan`). `signInHref(path)` → `/dang-nhap?next=<encodeURIComponent(path)>`.
- Guards: `AccountShell` (all `/tai-khoan/**`), the order screens and checkout redirect with `signInHref`; `useSession` re-evaluates at the expiry instant, on focus and visibility change.

### Suggested HTTP mapping for the real backend (non-binding)
| Function | Candidate |
|---|---|
| `signUp` | `POST /auth/register` → `201` + token |
| `signIn` | `POST /auth/login` → `200` + token (JWT, claims = `Session`) |
| `signOut` | client discards the token (stateless) |
| `getProfile` / `updateProfile` | `GET` / `PUT /me` |
| addresses | `GET/POST /me/addresses`, `PUT/DELETE /me/addresses/{id}`, `PUT /me/addresses/{id}/default` |

## Sequence diagram
```mermaid
sequenceDiagram
  actor U as Visitor
  participant F as SignInForm
  participant A as identity adapter
  participant S as Browser storage (shopsphere.mock-db)
  U->>F: identifier + password
  F->>A: signIn({identifier, password})
  A->>S: read users
  A->>A: SHA-256(salt:password), constant-time compare
  alt match
    A->>S: write session {userId, expiresAt = now + 7d}
    A-->>F: Session {userId, name, role, expiresAt}
    F->>U: router.replace(safeNextPath(next, "/tai-khoan"))
  else no account or wrong password
    A-->>F: ApiError 401 INVALID_CREDENTIALS
    F->>U: generic alert, password cleared
  end
```
```mermaid
sequenceDiagram
  actor U as Visitor
  participant F as SignUpForm
  participant A as identity adapter
  participant S as Browser storage
  U->>F: submit
  F->>F: validateSignUpForm (incl. confirm + terms)
  F->>A: signUp({name, email, phone, password})
  A->>A: validateSignUpInput, hash with new salt
  A->>S: transaction: check email/phone, push user, empty address book, session
  alt email or phone taken
    A-->>F: 409 EMAIL_TAKEN / PHONE_TAKEN {fields}
    F->>U: field error
  else ok
    A-->>F: Session
    F->>U: redirect
  end
```

## Data model
Stored in the mock database `shopsphere.mock-db` (`MockDb`): `users: StoredUser[]` (= `User` + `passwordSalt`, `passwordHash`), `session: { userId, expiresAt } | null`, `addresses: Record<userId, Address[]>`, `addressSeq`. `StoredUser` never leaves the adapter: `publicUser` strips salt and hash. Seeded demo user `u001` (demo-only). Ids `u001, u002…` (max + 1).

```mermaid
erDiagram
  USER ||--o{ ADDRESS : owns
  USER ||--o| SESSION : has
  USER { string id string name string email string phone string role string createdAt string passwordSalt string passwordHash }
  SESSION { string userId number expiresAt }
  ADDRESS { string id string label string recipient string phone string street boolean isDefault }
```

## Error model
`ApiError(status, { code, message, details })`, built by `commerceError`. Codes used here:

| Code | HTTP-like status | When | `details` |
|---|---|---|---|
| `VALIDATION_FAILED` | 422 | any input rule fails | `{ fields: { <field>: <Vietnamese message> } }` |
| `EMAIL_TAKEN` | 409 | sign-up email exists | `{ fields: { email } }` |
| `PHONE_TAKEN` | 409 | sign-up / profile phone belongs to another account | `{ fields: { phone } }` |
| `INVALID_CREDENTIALS` | 401 | wrong password or unknown account | none |
| `UNAUTHENTICATED` | 401 | no valid or expired session | none |
| `INVALID_ADDRESS` | 422 | unknown address id | `{ addressId }` |

Session invariants: valid strictly before `expiresAt` (7 days from issue, real clock); a stored session without `expiresAt` is signed out.

## Third-party integrations
N/A.

## Traceability — use case → operation → test
| Use case | Operation | Test | Result |
|---|---|---|---|
| UC-1 | `signIn`, `parseIdentifier` | `src/lib/api/accounts.test.ts` ("signIn", lines 77–112) · `src/features/identity/SignInForm.test.tsx` | pass |
| UC-2 | `signUp`, `validateSignUpForm` | `src/lib/api/accounts.test.ts` ("signUp", lines 14–76; no-plaintext test at line 30) · `src/lib/api/accountRules.test.ts` · `src/lib/api/passwordHash.test.ts` · `src/features/identity/SignUpForm.test.tsx` | pass |
| UC-3 | `getProfile`, `peekUser` | `src/features/identity/Profile.test.tsx` ("ProfileView", line 24) · `src/lib/api/accounts.test.ts:178` (no credentials exposed) | pass |
| UC-4 | `updateProfile` | `src/lib/api/accounts.test.ts` ("profile", lines 142–184) · `src/features/identity/Profile.test.tsx` ("ProfileEditForm", line 47) | pass |
| UC-5 | address functions | `src/features/identity/AddressBookPage.test.tsx` · `src/lib/api/accounts.test.ts:185` | pass |
| UC-6 | `safeNextPath`, `signInHref`, guards | `src/features/identity/safeNext.test.ts` · `AccountShell.test.tsx:30` · `src/features/checkout/CheckoutPage.test.tsx:46` | pass |
| UC-7 | `signOut`, `getSession`, `useSession` | `src/lib/api/accounts.test.ts` (lines 105–141) · `AccountShell.test.tsx:69,81` · `HeaderAccount.test.tsx` | pass |

## Compatibility & migration
- `Session` is now `{ userId, name, role, expiresAt }`; `User` gains `role`, `createdAt`, optional `gender`/`birthDate`, and `phone` is required; `SignInInput` is `{ identifier, password }` (was email only in 0010); new `signUp`, `getProfile`, `updateProfile`; new error codes `EMAIL_TAKEN`, `PHONE_TAKEN`; `MockDb.users`. Accepted by the PM as draft-contract changes; no external consumer exists.
- Browser data written before this change: a session stored without `expiresAt` counts as signed out (testers sign in once more); an older stored database with no `users` gets the demo account seeded.
- Real backend: replace `identity.ts`; password hashing must be bcrypt/argon2, session a stateless JWT carrying the `Session` facts. Rollback: not applicable to a mock.

## Assumptions & open questions
- Assumption: error `message` strings are Vietnamese and meant for display; a real backend should return codes and let the app map the text.
- Assumption: expiry uses the real clock, not the simulation offset.
- Open: the backend may want a refresh-token story and server-side lockout; none designed.
- Open (security, mock-only): SHA-256 with salt is not an acceptable credential hash outside this mock; `crypto.subtle` is unavailable on plain-http LAN addresses.

## Verification
- Agent: `tsc` 0 · lint clean · 582 tests / 42 files · `next build` green (25 pages) · browser run 39/39 checks twice, console clean.
- PM (independent): `npm run lint` exit 0 · `npm test` 42 files / 582 passed · `npm run build` exit 0.
- Doc cross-check: this contract was read against `lib/api/identity.ts`, `accountRules.ts`, `passwordHash.ts`, `lib/models/identity.ts`, `features/identity/safeNext.ts` on 2026-12-20.
