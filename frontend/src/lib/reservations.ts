export type DiningSessionKey = "LUNCH" | "DINNER";

export interface ReservationItem {
  id: string;
  customerFirstName: string;
  customerLastName: string;
  phoneNumber: string;
  reservationDate: string;
  arrivalTime: string;
  partySize: number;
  status: string;
}

export interface CapacitySummary {
  totalCapacity: number;
  occupiedCapacity: number;
  availableCapacity: number;
}

export interface SessionData {
  reservations: ReservationItem[];
  capacity: CapacitySummary;
}

export interface ReservationsResponse {
  date: string;
  sessions: Record<DiningSessionKey, SessionData>;
}

export type ReservationFieldKey =
  | "FIRST_NAME"
  | "LAST_NAME"
  | "PHONE_NUMBER"
  | "RESERVATION_DATE"
  | "ARRIVAL_TIME"
  | "PARTY_SIZE";

export interface CreateReservationRequest {
  customerFirstName: string;
  customerLastName: string;
  phoneNumber: string;
  reservationDate?: string;
  arrivalTime?: string;
  // Blank values are omitted so the backend reports MISSING instead of MALFORMED.
  partySize?: number;
}

export type CreateReservationResult =
  | { outcome: "created" }
  | {
      outcome: "invalid";
      field: ReservationFieldKey | null;
      reason: string | null;
    }
  | {
      outcome: "insufficient-capacity";
      diningSession: DiningSessionKey;
      availableCapacity: number;
      requestedPartySize: number;
    }
  | { outcome: "unconfirmed" }
  | { outcome: "failed"; message: string };

const GENERIC_ERROR =
  "Reservation data could not be loaded. Please try again.";

const CREATE_GENERIC_ERROR =
  "The reservation could not be created. Please try again.";

const CREATE_TIMEOUT_MS = 15_000;

const RESERVATION_FIELDS: readonly ReservationFieldKey[] = [
  "FIRST_NAME",
  "LAST_NAME",
  "PHONE_NUMBER",
  "RESERVATION_DATE",
  "ARRIVAL_TIME",
  "PARTY_SIZE",
];

const DINING_SESSIONS: readonly DiningSessionKey[] = ["LUNCH", "DINNER"];

const UNREACHABLE_ERROR =
  "The reservation service could not be reached. Please try again.";

async function readErrorDetail(response: Response): Promise<string> {
  try {
    const problem = (await response.json()) as { detail?: unknown };
    if (typeof problem.detail === "string" && problem.detail.length > 0) {
      return problem.detail;
    }
  } catch {
    // Not a Problem Details response; fall through to the status-based message.
  }
  return response.status >= 500 ? UNREACHABLE_ERROR : GENERIC_ERROR;
}

async function readJsonObject(
  response: Response,
): Promise<Record<string, unknown>> {
  try {
    const body: unknown = await response.json();
    return typeof body === "object" && body !== null
      ? (body as Record<string, unknown>)
      : {};
  } catch {
    return {};
  }
}

function isOneOf<T extends string>(
  values: readonly T[],
  value: unknown,
): value is T {
  return values.some((candidate) => candidate === value);
}

async function postReservation(
  request: CreateReservationRequest,
): Promise<Response | null> {
  try {
    return await fetch("/api/reservations", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(request),
      signal: AbortSignal.timeout(CREATE_TIMEOUT_MS),
    });
  } catch {
    return null;
  }
}

function toInvalidResult(
  problem: Record<string, unknown>,
): CreateReservationResult {
  return {
    outcome: "invalid",
    field: isOneOf(RESERVATION_FIELDS, problem.field) ? problem.field : null,
    reason: typeof problem.reason === "string" ? problem.reason : null,
  };
}

function toCapacityResult(
  problem: Record<string, unknown>,
): CreateReservationResult | null {
  if (
    isOneOf(DINING_SESSIONS, problem.diningSession) &&
    typeof problem.availableCapacity === "number" &&
    typeof problem.requestedPartySize === "number"
  ) {
    return {
      outcome: "insufficient-capacity",
      diningSession: problem.diningSession,
      availableCapacity: problem.availableCapacity,
      requestedPartySize: problem.requestedPartySize,
    };
  }
  return null;
}

// Network errors, timeouts and 5xx leave it unknown whether the reservation was saved.
function toFailedResult(status: number): CreateReservationResult {
  return status >= 500
    ? { outcome: "unconfirmed" }
    : { outcome: "failed", message: CREATE_GENERIC_ERROR };
}

export async function createReservation(
  request: CreateReservationRequest,
): Promise<CreateReservationResult> {
  const response = await postReservation(request);
  if (!response) {
    return { outcome: "unconfirmed" };
  }

  switch (response.status) {
    // The contract defines 201 as persisted, so the body is not needed.
    case 201:
      return { outcome: "created" };
    case 400:
      return toInvalidResult(await readJsonObject(response));
    case 409:
      return (
        toCapacityResult(await readJsonObject(response)) ??
        toFailedResult(response.status)
      );
    default:
      return toFailedResult(response.status);
  }
}

export async function fetchReservationsByDate(
  date: string,
): Promise<ReservationsResponse> {
  let response: Response;
  try {
    response = await fetch(`/api/reservations?date=${encodeURIComponent(date)}`);
  } catch {
    throw new Error(UNREACHABLE_ERROR);
  }

  if (!response.ok) {
    throw new Error(await readErrorDetail(response));
  }

  return (await response.json()) as ReservationsResponse;
}
