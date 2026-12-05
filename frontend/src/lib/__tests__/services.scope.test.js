import { describe, it, expect, vi, beforeEach } from "vitest";

const apiMock = vi.fn();
vi.mock("../api", () => ({
  api: (...args) => apiMock(...args)
}));
vi.mock("../cache", () => ({
  cached: (_key, _ttl, fn) => fn(),
  invalidate: vi.fn()
}));

import {
  memberService,
  trainerService,
  classService,
  equipmentService,
  attendanceService
} from "../services";

const ORG = { orgId: "org-1" };
const lastCall = () => apiMock.mock.calls.at(-1);

describe("org-scoped mutation services forward scope", () => {
  beforeEach(() => {
    apiMock.mockReset();
    apiMock.mockResolvedValue({ id: "x" });
  });

  it.each([
    ["memberService.update", () => memberService.update(ORG, "m1", { name: "A" }), "/api/members/m1", "PUT"],
    ["memberService.remove", () => memberService.remove(ORG, "m1"), "/api/members/m1", "DELETE"],
    ["trainerService.update", () => trainerService.update(ORG, "t1", { name: "A" }), "/api/trainers/t1", "PUT"],
    ["trainerService.remove", () => trainerService.remove(ORG, "t1"), "/api/trainers/t1", "DELETE"],
    ["classService.update", () => classService.update(ORG, "c1", { name: "A" }), "/api/classes/c1", "PUT"],
    ["classService.remove", () => classService.remove(ORG, "c1"), "/api/classes/c1", "DELETE"],
    ["equipmentService.update", () => equipmentService.update(ORG, "e1", { name: "A" }), "/api/equipment/e1", "PUT"],
    ["equipmentService.remove", () => equipmentService.remove(ORG, "e1"), "/api/equipment/e1", "DELETE"],
    ["attendanceService.checkOut", () => attendanceService.checkOut("a1", ORG), "/api/attendance/a1/check-out", "POST"],
  ])("%s sends scope with orgId", async (_name, call, path, method) => {
    await call();
    const [url, init] = lastCall();
    expect(url).toBe(path);
    expect(init.method).toBe(method);
    expect(init.scope).toMatchObject({ orgId: "org-1" });
  });

  it("member update/remove stay safe when scope is omitted (api falls back to stored org)", async () => {
    await memberService.remove(null, "m1");
    const [, init] = lastCall();
    expect(init.scope).toBeUndefined();
  });
});
