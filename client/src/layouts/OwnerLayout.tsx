import { useEffect } from "react";

import { Outlet } from "react-router-dom";

import AppShell from "@/components/common/layout/AppShell";
import Sidebar from "@/components/common/layout/Sidebar";
import Topbar from "@/components/common/layout/Topbar";

import { getOwner } from "@/features/auth/utils/auth.utils";
import { useOwnerLogout } from "@/features/auth/hooks";

import { useClaimAppSumoLicense } from "@/features/owner/license/hooks/useClaimAppSumoLicense";

import { ownerNavigation } from "@/config/navigation";

import { toast } from "sonner";

export default function OwnerLayout() {
  const { logout } = useOwnerLogout();

  const owner = getOwner();

  const { claim } = useClaimAppSumoLicense();

  /*
   * A customer who is already signed in and who arrives from AppSumo
   * is sent to the signup page, and the public route sends them back
   * here. The claim therefore has to be made from the layout, or the
   * licence would never be linked.
   *
   * <p>The token was captured when the application started and it is
   * handed out once, so a repeated render cannot present it twice.
   * The outcome is reported, because the customer has to know whether
   * the licence was linked.
   */
  useEffect(() => {
    let cancelled = false;

    void claim().then((outcome) => {
      if (cancelled) {
        return;
      }

      if (outcome === "linked") {
        toast.success(
          "Your AppSumo licence is linked to this mess."
        );
      } else if (outcome === "failed") {
        toast.error(
          "Your AppSumo licence could not be linked. Please " +
            "contact support."
        );
      }
    });

    return () => {
      cancelled = true;
    };

  }, [claim]);

  return (
    <AppShell
      sidebar={
        <Sidebar
          title="Smart Mess"
          subtitle="Meal Planning & Mess Operations"
          navigation={ownerNavigation}
          account={{
            name: owner?.fullName ?? "Mess Owner",
            role: "Mess Owner",
            onLogout: logout,
          }}
        />
      }
      topbar={
        <Topbar
          title={owner?.messName ?? "Smart Mess"}
        />
      }
    >
      <Outlet />
    </AppShell>
  );
}
