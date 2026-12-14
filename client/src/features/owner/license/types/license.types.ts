export type AppSumoLicense = {
  linked: boolean;
  status: string | null;
  tierCode: string | null;
  reconciled: boolean;
  maskedKey: string | null;
};

export type AppSumoPendingLicense = {
  stateId: number;
  maskedKey: string | null;
  status: string | null;
  tier: number | null;
  stagedAt: string | null;
  expiresAt: string | null;
};
