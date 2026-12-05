import {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails
} from "@firebase/rules-unit-testing";
import {
  doc,
  getDoc,
  getDocs,
  collection,
  addDoc,
  updateDoc,
  deleteDoc,
  setDoc
} from "firebase/firestore";
import { readFileSync } from "fs";
import process from "node:process";
import { afterAll, beforeAll, beforeEach, describe, it } from "vitest";

let testEnv;
const RULES = readFileSync(new URL("../../firestore.rules", import.meta.url), "utf8");

const ORG_A = "org-a";
const ORG_B = "org-b";

async function seedUser(uid, role) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), "users", uid), {
      role,
      username: `${role}-user`,
      status: "active"
    });
  });
}

async function seedMembership(uid, orgId, role, { userId = uid, status = "active" } = {}) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), "organization_memberships", uid), {
      user_id: userId,
      org_id: orgId,
      role,
      status
    });
  });
}

async function seedOrg(orgId) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), "organizations", orgId), { name: orgId });
  });
}

async function seedBranch(branchId, orgId, managerId = null) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), "branches", branchId), {
      org_id: orgId,
      name: branchId,
      manager_id: managerId
    });
  });
}

beforeAll(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: "gym-management-test",
    firestore: {
      rules: RULES,
      host: "127.0.0.1",
      port: Number(process.env.FIRESTORE_EMULATOR_PORT || 8080)
    }
  });
});

afterAll(async () => {
  await testEnv?.cleanup();
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

describe("Unauthenticated", () => {
  const COLLECTIONS = [
    "users",
    "organizations",
    "organization_memberships",
    "branches",
    "system_logs",
    "members",
    "attendance",
    "classes",
    "class_bookings",
    "trainers",
    "equipment",
    "membership_plans",
    "payments",
    "workout_plans",
    "diet_plans",
    "settings"
  ];
  COLLECTIONS.forEach((name) => {
    it(`read ${name} is denied`, async () => {
      const unauthDb = testEnv.unauthenticatedContext().firestore();
      await assertFails(getDocs(collection(unauthDb, name)));
    });
    it(`write to ${name} is denied`, async () => {
      const unauthDb = testEnv.unauthenticatedContext().firestore();
      await assertFails(addDoc(collection(unauthDb, name), { test: true }));
    });
  });
});

describe("User role (no org membership)", () => {
  const UID = "user-alice";
  const OTHER_UID = "user-bob";
  beforeEach(async () => {
    await seedUser(UID, "user");
    await seedUser(OTHER_UID, "user");
    await seedOrg(ORG_A);
    await seedBranch("branch-a1", ORG_A);
  });

  it("can read own profile", async () => {
    const db = testEnv.authenticatedContext(UID, { email_verified: true }).firestore();
    await assertSucceeds(getDoc(doc(db, "users", UID)));
  });
  it("cannot read another user profile", async () => {
    const db = testEnv.authenticatedContext(UID, { email_verified: true }).firestore();
    await assertFails(getDoc(doc(db, "users", OTHER_UID)));
  });
  it("cannot self-promote role", async () => {
    const db = testEnv.authenticatedContext(UID, { email_verified: true }).firestore();
    await assertFails(updateDoc(doc(db, "users", UID), { role: "admin" }));
  });
  it("can update own username", async () => {
    const db = testEnv.authenticatedContext(UID, { email_verified: true }).firestore();
    await assertSucceeds(updateDoc(doc(db, "users", UID), { username: "newname" }));
  });
  it("cannot create a doc for another user", async () => {
    const db = testEnv.authenticatedContext(UID, { email_verified: true }).firestore();
    await assertFails(setDoc(doc(db, "users", "new-random-uid"), { role: "user" }));
  });
  it("cannot read organizations without membership", async () => {
    const db = testEnv.authenticatedContext(UID, { email_verified: true }).firestore();
    await assertFails(getDoc(doc(db, "organizations", ORG_A)));
  });
  it("cannot read branches without membership", async () => {
    const db = testEnv.authenticatedContext(UID, { email_verified: true }).firestore();
    await assertFails(getDoc(doc(db, "branches", "branch-a1")));
  });
  it("cannot read organization_memberships", async () => {
    const db = testEnv.authenticatedContext(UID, { email_verified: true }).firestore();
    await assertFails(getDocs(collection(db, "organization_memberships")));
  });
});

describe("Retired legacy collections — denied for every role", () => {
  const LEGACY = [
    "members",
    "attendance",
    "classes",
    "class_bookings",
    "trainers",
    "equipment",
    "membership_plans",
    "payments",
    "workout_plans",
    "diet_plans",
    "settings"
  ];
  const ROLES = ["user", "staff", "manager", "owner"];

  for (const role of ROLES) {
    describe(`${role}`, () => {
      const UID = `${role}-legacy`;
      beforeEach(async () => {
        await seedUser(UID, role);
        await seedOrg(ORG_A);
        await seedMembership(UID, ORG_A, role === "owner" ? "org_owner" : role);
      });
      LEGACY.forEach((name) => {
        it(`cannot read ${name}`, async () => {
          const db = testEnv.authenticatedContext(UID, { email_verified: true }).firestore();
          await assertFails(getDocs(collection(db, name)));
        });
        it(`cannot write ${name}`, async () => {
          const db = testEnv.authenticatedContext(UID, { email_verified: true }).firestore();
          await assertFails(addDoc(collection(db, name), { test: true }));
        });
      });
    });
  }
});

describe("Org-scoped access (organization A vs B)", () => {
  const OWNER_A = "owner-a";
  const MANAGER_A = "mgr-a";
  const MEMBER_A = "member-a";
  const OWNER_B = "owner-b";

  beforeEach(async () => {
    await seedUser(OWNER_A, "owner");
    await seedUser(MANAGER_A, "manager");
    await seedUser(MEMBER_A, "user");
    await seedUser(OWNER_B, "owner");
    await seedOrg(ORG_A);
    await seedOrg(ORG_B);
    await seedBranch("branch-a1", ORG_A, MANAGER_A);
    await seedBranch("branch-b1", ORG_B);
    await seedMembership(OWNER_A, ORG_A, "org_owner");
    await seedMembership(MANAGER_A, ORG_A, "branch_manager");
    await seedMembership(MEMBER_A, ORG_A, "member");
    await seedMembership(OWNER_B, ORG_B, "org_owner");
  });

  const ctx = (uid) => testEnv.authenticatedContext(uid, { email_verified: true }).firestore();

  it("owner A reads own org and branches", async () => {
    await assertSucceeds(getDoc(doc(ctx(OWNER_A), "organizations", ORG_A)));
    await assertSucceeds(getDoc(doc(ctx(OWNER_A), "branches", "branch-a1")));
  });
  it("owner A cannot read org B", async () => {
    await assertFails(getDoc(doc(ctx(OWNER_A), "organizations", ORG_B)));
    await assertFails(getDoc(doc(ctx(OWNER_A), "branches", "branch-b1")));
  });
  it("member A reads org A (member read allowed) but not org B", async () => {
    await assertSucceeds(getDoc(doc(ctx(MEMBER_A), "organizations", ORG_A)));
    await assertFails(getDoc(doc(ctx(MEMBER_A), "organizations", ORG_B)));
  });
  it("owner A cannot create a branch in org B", async () => {
    await assertFails(addDoc(collection(ctx(OWNER_A), "branches"), { org_id: ORG_B, name: "evil" }));
  });
  it("owner A cannot forge membership in org B", async () => {
    await assertFails(setDoc(doc(ctx(OWNER_A), "organization_memberships", "fake"), {
      user_id: OWNER_A, org_id: ORG_B, role: "org_owner"
    }));
  });
  it("member cannot update org document", async () => {
    await assertFails(updateDoc(doc(ctx(MEMBER_A), "organizations", ORG_A), { name: "hacked" }));
  });
  it("owner can update own org", async () => {
    await assertSucceeds(updateDoc(doc(ctx(OWNER_A), "organizations", ORG_A), { name: "Renamed" }));
  });
  it("branch manager can update own-org branch but not other org's", async () => {
    await assertSucceeds(updateDoc(doc(ctx(MANAGER_A), "branches", "branch-a1"), { name: "HQ" }));
    await assertFails(updateDoc(doc(ctx(MANAGER_A), "branches", "branch-b1"), { name: "HQ" }));
  });
  it("member can read own membership doc", async () => {
    await assertSucceeds(getDoc(doc(ctx(MEMBER_A), "organization_memberships", MEMBER_A)));
  });
  it("member cannot read another member's membership doc", async () => {
    await assertFails(getDoc(doc(ctx(MEMBER_A), "organization_memberships", MANAGER_A)));
  });
  it("non-owner member cannot create memberships", async () => {
    await assertFails(setDoc(doc(ctx(MEMBER_A), "organization_memberships", "x"), {
      user_id: "x", org_id: ORG_A, role: "org_owner"
    }));
  });
  it("owner can update a member's role within own org", async () => {
    await assertSucceeds(updateDoc(doc(ctx(OWNER_A), "organization_memberships", MEMBER_A), { role: "staff" }));
  });
  it("owner cannot move a membership to another org", async () => {
    await assertFails(updateDoc(doc(ctx(OWNER_A), "organization_memberships", MEMBER_A), { org_id: ORG_B }));
  });
  it("owner cannot rewrite a membership's user_id", async () => {
    await assertFails(updateDoc(doc(ctx(OWNER_A), "organization_memberships", MEMBER_A), { user_id: OWNER_A }));
  });
  it("owner cannot grant platform_admin via membership", async () => {
    await assertFails(setDoc(doc(ctx(OWNER_A), "organization_memberships", "new-member"), {
      user_id: "new-member", org_id: ORG_A, role: "platform_admin"
    }));
  });
  it("owner cannot create membership whose user_id mismatches doc id", async () => {
    await assertFails(setDoc(doc(ctx(OWNER_A), "organization_memberships", "doc-x"), {
      user_id: "someone-else", org_id: ORG_A, role: "staff"
    }));
  });
  it("owner can delete a membership in own org", async () => {
    await assertSucceeds(deleteDoc(doc(ctx(OWNER_A), "organization_memberships", MEMBER_A)));
  });
  it("member cannot delete a membership", async () => {
    await assertFails(deleteDoc(doc(ctx(MEMBER_A), "organization_memberships", MANAGER_A)));
  });
  it("suspended member loses org access", async () => {
    await seedMembership(MEMBER_A, ORG_A, "member", { status: "suspended" });
    await assertFails(getDoc(doc(ctx(MEMBER_A), "organizations", ORG_A)));
    await assertFails(getDoc(doc(ctx(MEMBER_A), "branches", "branch-a1")));
  });
  it("inactive owner loses owner privileges", async () => {
    await seedMembership(OWNER_A, ORG_A, "org_owner", { status: "inactive" });
    await assertFails(updateDoc(doc(ctx(OWNER_A), "organizations", ORG_A), { name: "hijack" }));
  });
  it("branch manager cannot reassign manager_id", async () => {
    await assertFails(updateDoc(doc(ctx(MANAGER_A), "branches", "branch-a1"), { manager_id: MEMBER_A }));
  });
  it("branch manager cannot move branch to another org", async () => {
    await assertFails(updateDoc(doc(ctx(MANAGER_A), "branches", "branch-a1"), { org_id: ORG_B }));
  });
  it("named manager without membership cannot update branch", async () => {
    const NO_MEMBERSHIP = "ghost-manager";
    await seedUser(NO_MEMBERSHIP, "manager");
    await seedBranch("branch-ghost", ORG_A, NO_MEMBERSHIP);
    await assertFails(updateDoc(doc(ctx(NO_MEMBERSHIP), "branches", "branch-ghost"), { name: "hijack" }));
  });
  it("owner can delete own-org branch", async () => {
    await assertSucceeds(deleteDoc(doc(ctx(OWNER_A), "branches", "branch-a1")));
  });
  it("owner cannot delete other-org branch", async () => {
    await assertFails(deleteDoc(doc(ctx(OWNER_A), "branches", "branch-b1")));
  });
});

describe("Platform admin", () => {
  const ADMIN = "platform-admin";
  beforeEach(async () => {
    await seedUser(ADMIN, "platform_admin");
    await seedOrg(ORG_A);
    await seedOrg(ORG_B);
    await seedBranch("branch-a1", ORG_A);
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), "system_logs", "log-1"), {
        org_id: ORG_A, level: "info", message: "x"
      });
    });
  });
  const adminDb = () => testEnv.authenticatedContext(ADMIN, { email_verified: true }).firestore();

  it("reads any org and branch", async () => {
    await assertSucceeds(getDoc(doc(adminDb(), "organizations", ORG_B)));
    await assertSucceeds(getDoc(doc(adminDb(), "branches", "branch-a1")));
  });
  it("can create organizations", async () => {
    await assertSucceeds(setDoc(doc(adminDb(), "organizations", "org-new"), { name: "New" }));
  });
  it("can read system_logs", async () => {
    await assertSucceeds(getDoc(doc(adminDb(), "system_logs", "log-1")));
  });
});

describe("system_logs", () => {
  const MANAGER_A = "mgr-logs";
  const OUTSIDER = "outsider";
  beforeEach(async () => {
    await seedUser(MANAGER_A, "manager");
    await seedUser(OUTSIDER, "user");
    await seedOrg(ORG_A);
    await seedOrg(ORG_B);
    await seedMembership(MANAGER_A, ORG_A, "branch_manager");
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), "system_logs", "log-a"), {
        org_id: ORG_A, level: "info", message: "a"
      });
      await setDoc(doc(ctx.firestore(), "system_logs", "log-b"), {
        org_id: ORG_B, level: "info", message: "b"
      });
    });
  });
  const ctx = (uid) => testEnv.authenticatedContext(uid, { email_verified: true }).firestore();

  it("verified user can append a log", async () => {
    await assertSucceeds(addDoc(collection(ctx(OUTSIDER), "system_logs"), { level: "info", message: "hi" }));
  });
  it("org manager reads own-org logs", async () => {
    await assertSucceeds(getDoc(doc(ctx(MANAGER_A), "system_logs", "log-a")));
  });
  it("org manager cannot read other-org logs", async () => {
    await assertFails(getDoc(doc(ctx(MANAGER_A), "system_logs", "log-b")));
  });
  it("non-member cannot read logs", async () => {
    await assertFails(getDoc(doc(ctx(OUTSIDER), "system_logs", "log-a")));
  });
  it("org manager cannot delete other-org log", async () => {
    await assertFails(deleteDoc(doc(ctx(MANAGER_A), "system_logs", "log-b")));
  });
  it("member cannot inject a log into another org's feed", async () => {
    await seedMembership(OUTSIDER, ORG_A, "member");
    await assertFails(addDoc(collection(ctx(OUTSIDER), "system_logs"), { org_id: ORG_B, level: "info", message: "spam" }));
  });
  it("member can append a log scoped to own org", async () => {
    await seedMembership(OUTSIDER, ORG_A, "member");
    await assertSucceeds(addDoc(collection(ctx(OUTSIDER), "system_logs"), { org_id: ORG_A, level: "info", message: "ok" }));
  });
});

describe("Catch-all denies unknown collections", () => {
  const UID = "anyone";
  beforeEach(async () => {
    await seedUser(UID, "owner");
  });
  it("read unknown collection denied", async () => {
    const db = testEnv.authenticatedContext(UID, { email_verified: true }).firestore();
    await assertFails(getDocs(collection(db, "secret_data")));
  });
  it("write unknown collection denied", async () => {
    const db = testEnv.authenticatedContext(UID, { email_verified: true }).firestore();
    await assertFails(addDoc(collection(db, "secret_data"), { x: 1 }));
  });
});
