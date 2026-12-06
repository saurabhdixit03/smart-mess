import {
  Home,
  Users,
  UtensilsCrossed,
  ClipboardList,
  HandPlatter,
  Receipt,
  BarChart3,
  BrainCircuit,
  Settings,
  Building2,
} from "lucide-react";

import type { LucideIcon } from "lucide-react";

import { ROUTES } from "@/constants/routes";

export type NavigationItem = {
  label: string;
  title: string;
  path: string;
  icon: LucideIcon;

  /**
   * Whether the item stays active on a child route of its own
   * path. It is used by a section that has its own sub-pages.
   */
  matchPrefix?: boolean;
};

export const ownerNavigation: NavigationItem[] = [
  {
    label: "Dashboard",
    title: "Dashboard",
    path: ROUTES.DASHBOARD,
    icon: Home,
  },
  {
    label: "Customers",
    title: "Customer Management",
    path: ROUTES.CUSTOMERS,
    icon: Users,
  },
  {
    label: "Menu",
    title: "Menu Management",
    path: ROUTES.MENU,
    icon: UtensilsCrossed,
  },
  {
    label: "Meal Collection",
    title: "Meal Records",
    path: ROUTES.MEAL_RECORDS,
    icon: HandPlatter,
  },
  {
    label: "Bills",
    title: "Bills",
    path: ROUTES.BILLING,
    icon: Receipt,
  },
  {
    label: "Insights",
    title: "Business Insights",
    path: ROUTES.INSIGHTS,
    icon: BarChart3,
  },
  {
    label: "Menu Insights",
    title: "Menu Insights",
    path: ROUTES.MENU_INSIGHTS,
    icon: BrainCircuit,
    matchPrefix: true,
  },
  {
    label: "Settings",
    title: "Settings",
    path: ROUTES.SETTINGS,
    icon: Settings,
  },
];

export const customerNavigation: NavigationItem[] = [
  {
    label: "Today's Menu",
    title: "Today's Menu",
    path: "/customer",
    icon: UtensilsCrossed,
  },
  {
    label: "My Meals",
    title: "My Meals",
    path: ROUTES.MY_MEALS,
    icon: ClipboardList,
  },
  {
    label: "My Bills",
    title: "My Bills",
    path: ROUTES.MY_BILLS,
    icon: Receipt,
  },
  {
    label: "Mess Details",
    title: "Mess Details",
    path: ROUTES.MESS_DETAILS,
    icon: Building2,
  },
];