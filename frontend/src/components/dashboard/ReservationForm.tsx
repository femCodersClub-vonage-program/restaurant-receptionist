"use client";

import { useEffect, useId, useRef, useState } from "react";
import type {
  ChangeEvent,
  FormEvent,
  InputHTMLAttributes,
  RefObject,
} from "react";

import { Alert, Button, Card, FormField, Input } from "@/components/ui";
import { formatReadableDate } from "@/lib/dates";
import {
  createReservation,
  type CreateReservationRequest,
  type CreateReservationResult,
  type DiningSessionKey,
  type ReservationFieldKey,
} from "@/lib/reservations";

export interface ReservationFormProps {
  defaultDate: string;
  arrivalWindowsHint: string;
  onCreated: (reservationDate: string) => void;
  onBusyChange: (busy: boolean) => void;
  onClose: () => void;
}

interface ReservationFormValues {
  customerFirstName: string;
  customerLastName: string;
  phoneNumber: string;
  partySize: string;
  reservationDate: string;
  arrivalTime: string;
}

type FieldKey = keyof ReservationFormValues;

interface Feedback {
  variant: "success" | "error";
  title: string;
  message: string;
}

const LABELS: Record<FieldKey, string> = {
  customerFirstName: "First name",
  customerLastName: "Last name",
  phoneNumber: "Phone",
  partySize: "Party size",
  reservationDate: "Reservation date",
  arrivalTime: "Arrival time",
};

const FIELD_KEYS: Record<ReservationFieldKey, FieldKey> = {
  FIRST_NAME: "customerFirstName",
  LAST_NAME: "customerLastName",
  PHONE_NUMBER: "phoneNumber",
  PARTY_SIZE: "partySize",
  RESERVATION_DATE: "reservationDate",
  ARRIVAL_TIME: "arrivalTime",
};

const SESSION_TITLES: Record<DiningSessionKey, string> = {
  LUNCH: "Lunch",
  DINNER: "Dinner",
};

const EMPTY_VALUES = {
  customerFirstName: "",
  customerLastName: "",
  phoneNumber: "",
  partySize: "",
  arrivalTime: "",
};

type ReasonMessage = (label: string, arrivalWindowsHint: string) => string;

const REASON_MESSAGES: Record<string, ReasonMessage> = {
  MISSING: (label) => `${label} is required.`,
  INVALID_FORMAT: () =>
    "Enter a Spanish phone number with nine digits starting with 6, 7, 8, or 9.",
  PAST_DATE: () => "The reservation date cannot be in the past.",
  TIME_NOT_IN_FUTURE: () => "Choose a time later than the current time.",
  OUTSIDE_ARRIVAL_WINDOW: (_label, hint) =>
    `Choose a time within the arrival windows: ${hint}.`,
  OUT_OF_RANGE: () =>
    "Party size must be at least 1 and no more than a service's capacity.",
};

function fieldMessage(
  key: FieldKey,
  reason: string | null,
  arrivalWindowsHint: string,
): string {
  const message = REASON_MESSAGES[reason ?? ""];
  return message
    ? message(LABELS[key], arrivalWindowsHint)
    : `Enter a valid ${LABELS[key].toLowerCase()}.`;
}

// Blank values are omitted so the backend reports MISSING instead of MALFORMED.
function toRequest(values: ReservationFormValues): CreateReservationRequest {
  return {
    customerFirstName: values.customerFirstName,
    customerLastName: values.customerLastName,
    phoneNumber: values.phoneNumber,
    reservationDate: values.reservationDate || undefined,
    arrivalTime: values.arrivalTime || undefined,
    partySize: values.partySize === "" ? undefined : Number(values.partySize),
  };
}

interface Outcome {
  created?: boolean;
  feedback?: Feedback;
  fieldErrors?: Partial<Record<FieldKey, string>>;
}

function errorOutcome(title: string, message: string): Outcome {
  return { feedback: { variant: "error", title, message } };
}

function toInvalidOutcome(
  result: Extract<CreateReservationResult, { outcome: "invalid" }>,
  arrivalWindowsHint: string,
): Outcome {
  if (result.field === null) {
    return errorOutcome(
      "Reservation not made",
      "The reservation details are not valid. Check them and try again.",
    );
  }
  const key = FIELD_KEYS[result.field];
  return {
    fieldErrors: { [key]: fieldMessage(key, result.reason, arrivalWindowsHint) },
  };
}

function toOutcome(
  result: CreateReservationResult,
  reservationDate: string,
  arrivalWindowsHint: string,
): Outcome {
  switch (result.outcome) {
    case "created":
      return {
        created: true,
        feedback: {
          variant: "success",
          title: "Reservation confirmed",
          message: `Reservation for ${formatReadableDate(reservationDate)} was saved. The dashboard shows that date.`,
        },
      };
    case "invalid":
      return toInvalidOutcome(result, arrivalWindowsHint);
    case "insufficient-capacity":
      return errorOutcome(
        "Not enough capacity",
        `Available in ${SESSION_TITLES[result.diningSession]}: ${result.availableCapacity}. Requested: ${result.requestedPartySize}. No reservation was made.`,
      );
    case "unconfirmed":
      return errorOutcome(
        "Reservation not confirmed",
        reservationDate
          ? `The reservation service could not confirm the reservation. Open the dashboard for ${reservationDate} and refresh to check whether it was saved before trying again.`
          : "The reservation service could not confirm the reservation. Check the reservation details and refresh the dashboard before trying again.",
      );
    case "failed":
      return errorOutcome("Reservation not made", result.message);
  }
}

interface FieldDefinition {
  key: FieldKey;
  helpText?: (arrivalWindowsHint: string) => string;
  inputProps: InputHTMLAttributes<HTMLInputElement>;
}

const FIELDS: FieldDefinition[] = [
  { key: "customerFirstName", inputProps: { autoComplete: "off" } },
  { key: "customerLastName", inputProps: { autoComplete: "off" } },
  {
    key: "phoneNumber",
    helpText: () =>
      "Nine digits starting with 6, 7, 8, or 9. The +34 prefix, spaces, and hyphens are optional.",
    inputProps: { type: "tel", inputMode: "tel", autoComplete: "off" },
  },
  {
    key: "partySize",
    inputProps: { type: "number", inputMode: "numeric", step: 1 },
  },
  { key: "reservationDate", inputProps: { type: "date" } },
  {
    key: "arrivalTime",
    helpText: (hint) => `Arrival windows: ${hint}.`,
    inputProps: { type: "time" },
  },
];

interface ReservationFieldsProps {
  values: ReservationFormValues;
  errors: Partial<Record<FieldKey, string>>;
  arrivalWindowsHint: string;
  disabled: boolean;
  onChange: (
    field: FieldKey,
  ) => (event: ChangeEvent<HTMLInputElement>) => void;
}

function ReservationFields({
  values,
  errors,
  arrivalWindowsHint,
  disabled,
  onChange,
}: ReservationFieldsProps) {
  return (
    <fieldset disabled={disabled} className="grid min-w-0 gap-4 sm:grid-cols-2">
      <legend className="sr-only">Reservation details</legend>
      {FIELDS.map(({ key, helpText, inputProps }) => (
        <FormField
          key={key}
          label={LABELS[key]}
          required
          error={errors[key]}
          helpText={helpText?.(arrivalWindowsHint)}
        >
          {(controlProps) => (
            <Input
              {...controlProps}
              {...inputProps}
              className="disabled:opacity-50"
              name={key}
              value={values[key]}
              onChange={onChange(key)}
            />
          )}
        </FormField>
      ))}
    </fieldset>
  );
}

function useFormFocus(
  formRef: RefObject<HTMLFormElement | null>,
  feedbackRef: RefObject<HTMLDivElement | null>,
  pendingRef: RefObject<HTMLParagraphElement | null>,
  feedback: Feedback | null,
  fieldErrors: Partial<Record<FieldKey, string>>,
  submitting: boolean,
) {
  useEffect(() => {
    formRef.current?.querySelector("input")?.focus();
  }, [formRef]);

  useEffect(() => {
    if (feedback) {
      feedbackRef.current?.focus();
    }
  }, [feedback, feedbackRef]);

  useEffect(() => {
    if (submitting) {
      pendingRef.current?.focus();
    }
  }, [submitting, pendingRef]);

  // Focus runs after render so the error text and aria-describedby already exist.
  useEffect(() => {
    const key = (Object.keys(fieldErrors) as FieldKey[]).find(
      (field) => fieldErrors[field],
    );
    if (key) {
      (formRef.current?.elements.namedItem(key) as HTMLElement | null)?.focus();
    }
  }, [fieldErrors, formRef]);
}

type ReservationFormOptions = Pick<
  ReservationFormProps,
  "defaultDate" | "arrivalWindowsHint" | "onCreated" | "onBusyChange"
>;

function useReservationForm({
  defaultDate,
  arrivalWindowsHint,
  onCreated,
  onBusyChange,
}: ReservationFormOptions) {
  const [values, setValues] = useState<ReservationFormValues>({
    ...EMPTY_VALUES,
    reservationDate: defaultDate,
  });
  const [fieldErrors, setFieldErrors] = useState<
    Partial<Record<FieldKey, string>>
  >({});
  const [feedback, setFeedback] = useState<Feedback | null>(null);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    onBusyChange(submitting);
    return () => onBusyChange(false);
  }, [submitting, onBusyChange]);

  function handleChange(field: FieldKey) {
    return (event: ChangeEvent<HTMLInputElement>) => {
      const { value } = event.target;
      setValues((current) => ({ ...current, [field]: value }));
      setFieldErrors((current) =>
        current[field] ? { ...current, [field]: undefined } : current,
      );
    };
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) {
      return;
    }

    setSubmitting(true);
    setFeedback(null);
    setFieldErrors({});

    const result = await createReservation(toRequest(values));
    setSubmitting(false);

    const outcome = toOutcome(
      result,
      values.reservationDate,
      arrivalWindowsHint,
    );
    if (outcome.created) {
      setValues((current) => ({ ...current, ...EMPTY_VALUES }));
      onCreated(values.reservationDate);
    }
    setFeedback(outcome.feedback ?? null);
    setFieldErrors(outcome.fieldErrors ?? {});
  }

  return { values, fieldErrors, feedback, submitting, handleChange, handleSubmit };
}

export function ReservationForm({
  defaultDate,
  arrivalWindowsHint,
  onCreated,
  onBusyChange,
  onClose,
}: ReservationFormProps) {
  const headingId = useId();
  const formRef = useRef<HTMLFormElement>(null);
  const feedbackRef = useRef<HTMLDivElement>(null);
  const pendingRef = useRef<HTMLParagraphElement>(null);
  const {
    values,
    fieldErrors,
    feedback,
    submitting,
    handleChange,
    handleSubmit,
  } = useReservationForm({
    defaultDate,
    arrivalWindowsHint,
    onCreated,
    onBusyChange,
  });

  useFormFocus(formRef, feedbackRef, pendingRef, feedback, fieldErrors, submitting);

  return (
    <Card className="p-6">
      <form
        id="new-reservation-form"
        ref={formRef}
        noValidate
        aria-labelledby={headingId}
        onSubmit={handleSubmit}
        className="flex flex-col gap-6"
      >
        <h2 id={headingId} className="text-heading-md">
          New reservation
        </h2>

        {feedback && (
          <div ref={feedbackRef} tabIndex={-1}>
            <Alert variant={feedback.variant} title={feedback.title}>
              {feedback.message}
            </Alert>
          </div>
        )}

        <p className="text-label text-foreground-muted">
          Fields marked * are required.
        </p>

        <ReservationFields
          values={values}
          errors={fieldErrors}
          arrivalWindowsHint={arrivalWindowsHint}
          disabled={submitting}
          onChange={handleChange}
        />

        <p className="text-label text-foreground-muted">
          Read the details back to the customer and get their confirmation
          before submitting.
        </p>

        <p ref={pendingRef} role="status" tabIndex={-1} className="text-body text-foreground-muted">
          {submitting ? "Saving reservation…" : ""}
        </p>

        <div className="flex flex-wrap gap-3">
          <Button type="submit" loading={submitting}>
            Create reservation
          </Button>
          <Button variant="secondary" onClick={onClose} disabled={submitting}>
            Cancel
          </Button>
        </div>
      </form>
    </Card>
  );
}
