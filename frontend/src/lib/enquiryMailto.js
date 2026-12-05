/**
 * Builds a mailto: draft for manual follow-up from the Platform Admin
 * dashboard. Nothing is sent automatically — the admin's own email client
 * opens with a prefilled draft, and contact is only recorded via the explicit
 * mark-contacted endpoint afterwards.
 */

function build(d, subject, bodyLines) {
  const name = d.full_name?.trim() || "there";
  const org = d.organization_name?.trim() || "your gym";
  const body = bodyLines(name, org).join("\n");
  return `mailto:${encodeURIComponent(d.email ?? "")}?subject=${encodeURIComponent(subject)}&body=${encodeURIComponent(body)}`;
}

/** Draft for public Contact Us enquiries. */
export function buildMailto(d) {
  return build(d, "Following up on your GymPro enquiry", (name, org) => [
    `Hello ${name},`,
    "",
    "Thank you for your interest in GymPro.",
    `We received your enquiry regarding ${org} and would be happy to understand your requirements and explain how GymPro can help manage your gym operations.`,
    "",
    "Please reply to this email or let us know a convenient time to connect.",
    "",
    "Regards,",
    "GymPro Team",
  ]);
}

/** Draft for activation requests (public form or converted enquiries). */
export function buildActivationMailto(d) {
  return build(d, "Following up on your GymPro activation request", (name, org) => [
    `Hello ${name},`,
    "",
    "Thank you for your interest in GymPro.",
    `We received your request to activate GymPro for ${org} and would be happy to review your application, answer any questions and explain the next steps.`,
    "",
    "Please reply to this email or let us know a convenient time to connect.",
    "",
    "Regards,",
    "GymPro Team",
  ]);
}

const fmtExpiry = (iso) => {
  const d = iso ? new Date(iso) : null;
  return d && !Number.isNaN(d.getTime()) ? d.toLocaleDateString() : "the expiry date shown at issuance";
};

/**
 * Delivery draft containing the one-time raw activation key. `issued` is the
 * immediate issue-key response ({key, intended_email, expires_at}); `d` is the
 * request detail for applicant/org context. The raw key appears ONLY in this
 * draft — it is never persisted or sent anywhere else.
 */
export function buildKeyDeliveryMailto(d, issued) {
  const name = d.full_name?.trim() || "there";
  const org = d.organization_name?.trim() || "your gym";
  const email = issued?.intended_email || d.email || "";
  const key = issued?.key || "";
  const expiry = fmtExpiry(issued?.expires_at);
  const body = [
    `Hello ${name},`,
    "",
    `Thank you for choosing GymPro for ${org}.`,
    "",
    "Your gym activation request has been approved.",
    "",
    "Your activation key is:",
    "",
    key,
    "",
    "This key:",
    `- Is exclusively linked to ${email}.`,
    `- Expires on ${expiry}.`,
    "- Can only be redeemed using the matching verified email account.",
    "- Can be redeemed once.",
    "",
    "To activate your gym:",
    "",
    "1. Visit the GymPro application.",
    `2. Register or sign in using ${email}.`,
    "3. Verify your email address.",
    "4. Enter your activation key.",
    "5. Complete the activation process.",
    "",
    "Please keep this activation key confidential.",
    "",
    "Regards,",
    "GymPro Team",
  ].join("\n");
  return `mailto:${encodeURIComponent(email)}?subject=${encodeURIComponent("Your GymPro Activation Key")}&body=${encodeURIComponent(body)}`;
}
