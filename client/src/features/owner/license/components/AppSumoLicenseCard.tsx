import {
  CheckCircle2,
  KeyRound,
  Link2,
  ShieldAlert,
} from "lucide-react";

import Button from "@/components/common/ui/Button/Button";

import type {
  AppSumoLicense,
  AppSumoPendingLicense,
} from "../types/license.types";

type AppSumoLicenseCardProps = {
  license: AppSumoLicense | null;
  pending: AppSumoPendingLicense[];
  loading: boolean;
  error: string | null;
  outcome: string | null;
  starting: boolean;
  confirming: boolean;
  resuming: boolean;
  onStart: () => void;
  onConfirm: (stateId: number) => void;
  onResume: () => void;
};

type StatusTone = {
  label: string;
  className: string;
};

/**
 * The commercial licence of the mess, as shown in the settings.
 *
 * <p>The section is deliberately small. AppSumo is a licensing channel
 * and not a part of the product, so the screen shows the linked
 * status, the tier and the error, and nothing else.
 */
export function AppSumoLicenseCard({
  license,
  pending,
  loading,
  error,
  outcome,
  starting,
  confirming,
  resuming,
  onStart,
  onConfirm,
  onResume,
}: AppSumoLicenseCardProps) {
  const tone = resolveTone(license);

  return (
    <section className="interactive-surface flex min-w-0 flex-col rounded-xl border border-[var(--color-border)] bg-[var(--color-surface)] p-4">
      <div className="flex items-center gap-3">
        <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-[var(--color-primary)]/10 text-[var(--color-primary)]">
          <KeyRound size={18} aria-hidden="true" />
        </div>

        <h2 className="min-w-0 text-base font-semibold tracking-tight text-[var(--color-text)]">
          AppSumo Licence
        </h2>
      </div>

      <p className="mt-2 text-xs leading-5 text-[var(--color-text-secondary)]">
        Link the AppSumo licence of this mess. It is optional, and it
        is not needed to use Smart Mess.
      </p>

      {loading && (
        <p className="mt-4 text-sm text-[var(--color-text-secondary)]">
          Loading licence...
        </p>
      )}

      {!loading && error && (
        <p
          role="alert"
          className="mt-4 text-sm text-red-500"
        >
          {error}
        </p>
      )}

      {!loading && outcome && (
        <p
          role="status"
          className="mt-4 text-sm text-[var(--color-text-secondary)]"
        >
          {describeOutcome(outcome)}
        </p>
      )}

      {!loading && !error && (
        <div className="mt-4 space-y-3">
          {license?.linked ? (
            <div className="space-y-2">
              <div className="flex items-center gap-2">
                {tone.icon}
                <span
                  className={`text-sm font-medium ${tone.className}`}
                >
                  {tone.label}
                </span>
              </div>

              {license.tierCode && (
                <p className="text-xs text-[var(--color-text-secondary)]">
                  Tier: {license.tierCode}
                </p>
              )}

              {license.maskedKey && (
                <p className="text-xs text-[var(--color-text-secondary)]">
                  Key: {maskKey(license.maskedKey)}
                </p>
              )}
            </div>
          ) : (
            <p className="text-sm text-[var(--color-text-secondary)]">
              No licence is linked to this mess.
            </p>
          )}

          {pending.map((staged) => (
            <div
              key={staged.stateId}
              className="rounded-lg border border-[var(--color-border)] p-3"
            >
              <div className="flex items-center gap-2">
                <Link2
                  size={15}
                  aria-hidden="true"
                  className="text-[var(--color-text-secondary)]"
                />

                <span className="text-sm font-medium text-[var(--color-text)]">
                  Licence ready to link
                </span>
              </div>

              <p className="mt-1 text-xs text-[var(--color-text-secondary)]">
                {staged.maskedKey
                  ? `Key: ${staged.maskedKey}`
                  : "The licence was retrieved from AppSumo."}
                {staged.tier !== null && ` · Tier ${staged.tier}`}
              </p>

              <Button
                variant="primary"
                size="sm"
                disabled={confirming}
                onClick={() => onConfirm(staged.stateId)}
              >
                {confirming ? "Linking..." : "Link Licence"}
              </Button>
            </div>
          ))}

          {!license?.linked && pending.length === 0 && (
            <div className="flex flex-wrap gap-2">
              <Button
                variant="secondary"
                size="sm"
                disabled={starting}
                onClick={onStart}
              >
                {starting ? "Starting..." : "Connect AppSumo Licence"}
              </Button>

              {/*
               * A customer whose handoff credential was lost cannot
               * recover it, because only a hash of the token was
               * stored. The resume sends them to AppSumo again, and
               * the callback reuses the flow that already holds the
               * licence and issues a fresh token for it.
               */}
              <Button
                variant="secondary"
                size="sm"
                disabled={resuming}
                onClick={onResume}
              >
                {resuming
                  ? "Resuming..."
                  : "Resume AppSumo Activation"}
              </Button>
            </div>
          )}
        </div>
      )}
    </section>
  );
}

/**
 * The message of the outcome of the AppSumo callback.
 */
function describeOutcome(outcome: string): string {
  if (outcome === "staged") {
    return "The licence was retrieved from AppSumo. Link it below to finish.";
  }

  if (outcome === "cancelled") {
    return "The AppSumo authorisation was cancelled. Nothing was linked.";
  }

  if (outcome === "linked") {
    return "The AppSumo licence is linked to this mess.";
  }

  return "The AppSumo linking request finished.";
}

/**
 * Masks the license key.
 *
 * <p>The backend already masks the key, so this is a second line of
 * defence. A key that reaches the screen in full would let anyone
 * who sees the screen activate the licence, so the component masks it
 * again rather than trusting the value it was given.
 */
function maskKey(maskedKey: string): string {
  if (maskedKey.length <= 8) {
    return "*".repeat(maskedKey.length);
  }

  return `${"*".repeat(8)}${maskedKey.slice(8)}`;
}

/**
 * The status of the licence, as a label and a colour.
 */
function resolveTone(
  license: AppSumoLicense | null
): StatusTone & { icon: React.ReactNode } {
  if (!license?.linked) {
    return {
      label: "Not linked",
      className: "text-[var(--color-text-secondary)]",
      icon: (
        <ShieldAlert
          size={16}
          aria-hidden="true"
          className="text-[var(--color-text-secondary)]"
        />
      ),
    };
  }

  if (license.status === "DEACTIVATED") {
    return {
      label: "Deactivated",
      className: "text-red-500",
      icon: (
        <ShieldAlert
          size={16}
          aria-hidden="true"
          className="text-red-500"
        />
      ),
    };
  }

  if (license.status === "ACTIVE") {
    return {
      label: "Active",
      className: "text-emerald-600",
      icon: (
        <CheckCircle2
          size={16}
          aria-hidden="true"
          className="text-emerald-600"
        />
      ),
    };
  }

  return {
    label: "Inactive",
    className: "text-amber-600",
    icon: (
      <ShieldAlert
        size={16}
        aria-hidden="true"
        className="text-amber-600"
        />
    ),
  };
}
