import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";

// Authenticated org-owner context for every route test.
let orgLoading = false;
let permissionOk = true;
const memberships = [{ org_id: "org1", role: "org_owner", status: "active" }];

vi.mock("../contexts/AuthContext", () => ({
  AuthProvider: ({ children }) => children,
  useAuth: () => ({
    user: { id: "u1", email: "owner@x.com", platformAdmin: false },
    isAuthenticated: true,
    isLoading: false,
    configError: null,
    refreshProfile: vi.fn()
  })
}));

vi.mock("../contexts/OrganizationContext", () => ({
  OrganizationProvider: ({ children }) => children,
  useOrganization: () => ({
    currentOrganization: { id: "org1", name: "Gym" },
    currentBranch: null,
    organizations: [{ id: "org1", name: "Gym" }],
    branches: [],
    memberships,
    isLoading: orgLoading,
    loadError: false,
    retryOrganizationContext: vi.fn(),
    hasPermission: () => permissionOk,
    switchOrganization: vi.fn(),
    switchBranch: vi.fn()
  })
}));

vi.mock("../components/layout/Layout", async () => {
  const { Outlet } = await import("react-router-dom");
  return { default: ({ children }) => <>{children}<Outlet /></> };
});

vi.mock("../pages/auth/Login", () => ({ default: () => <div>PAGE:Login</div> }));

const stub = (name) => ({ default: () => <div>PAGE:{name}</div> });
vi.mock("../pages/payments/Billing", () => stub("Billing"));
vi.mock("../pages/payments/Expenses", () => stub("Expenses"));
vi.mock("../pages/payments/Payroll", () => stub("Payroll"));
vi.mock("../pages/payments/Finance", () => stub("Finance"));
vi.mock("../pages/members/Reconciliation", () => stub("Reconciliation"));
vi.mock("../pages/payments/Payments", () => stub("Payments"));
vi.mock("../pages/workouts/PersonalTraining", () => stub("PersonalTraining"));
vi.mock("../pages/attendance/Attendance", () => stub("Attendance"));
vi.mock("../pages/classes/Classes", () => stub("Classes"));
vi.mock("../pages/workouts/WorkoutPlans", () => stub("WorkoutPlans"));
vi.mock("../pages/inventory/Equipment", () => stub("Equipment"));
vi.mock("../pages/inventory/Inventory", () => stub("Inventory"));
vi.mock("../pages/members/Members", () => stub("Members"));
vi.mock("../pages/dashboard/Dashboard", () => stub("Dashboard"));
vi.mock("../pages/portal/MemberPortal", () => stub("MemberPortal"));
vi.mock("../pages/trainers/TrainerPortal", () => stub("TrainerPortal"));

import App from "../App";

async function go(path) {
  window.location.hash = `#${path}`;
  render(<App />);
}

beforeEach(() => {
  orgLoading = false;
  permissionOk = true;
});

describe("App routing — route-to-component mapping", () => {
  it.each([
    ["/billing", "Billing"],
    ["/expenses", "Expenses"],
    ["/payroll", "Payroll"],
    ["/finance", "Finance"],
    ["/reconciliation", "Reconciliation"],
    ["/payments", "Payments"],
    ["/personal-training", "PersonalTraining"],
    ["/attendance", "Attendance"],
    ["/classes", "Classes"],
    ["/workouts", "WorkoutPlans"],
    ["/equipment", "Equipment"],
    ["/inventory", "Inventory"],
    ["/members", "Members"]
  ])("%s renders %s — not a sibling page", async (path, name) => {
    await go(path);
    expect(await screen.findByText(`PAGE:${name}`)).toBeInTheDocument();
    // Guard against the reported bug: finance pages must never show Reconciliation.
    if (name !== "Reconciliation") {
      expect(screen.queryByText("PAGE:Reconciliation")).not.toBeInTheDocument();
    }
  });

  it("direct navigation to /billing does not render Reconciliation", async () => {
    await go("/billing");
    expect(await screen.findByText("PAGE:Billing")).toBeInTheDocument();
    expect(screen.queryByText("PAGE:Reconciliation")).not.toBeInTheDocument();
  });

  it("denies a capability the role lacks and redirects home", async () => {
    permissionOk = false;
    await go("/billing");
    // ProtectedRoute redirects to "/" → RoleHome → Dashboard for org_owner.
    expect(await screen.findByText("PAGE:Dashboard")).toBeInTheDocument();
    expect(screen.queryByText("PAGE:Billing")).not.toBeInTheDocument();
  });

  it("shows a loading state instead of redirecting while org context loads", async () => {
    orgLoading = true;
    await go("/billing");
    // ProtectedRoute renders its spinner while org context is unresolved —
    // it must not redirect to "/" or render the page prematurely.
    await waitFor(() => {
      expect(document.querySelector(".animate-spin")).toBeTruthy();
    });
    expect(screen.queryByText("PAGE:Billing")).not.toBeInTheDocument();
    expect(screen.queryByText("PAGE:Dashboard")).not.toBeInTheDocument();
  });
});
