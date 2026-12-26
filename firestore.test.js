const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_store_owner";
const BOB_UID = "bob_other_user";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProductPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  const raw = {
    userId: uid,
    name: "منشار كهربائي دائري",
    description: "منشار كهربائي قوي بقدرة 1800 واط لقص الخشب والصفائح بدقة عالية.",
    priceDzd: 14500.0,
    category: "power_tools",
    inStock: true,
    presetImageKey: "saw",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
  return Object.fromEntries(
    Object.entries(raw).filter(([, value]) => value !== undefined)
  );
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read, list, create, update, or delete products", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ref = unauthDb.collection("users").doc(ALICE_UID).collection("products");

  await assertFails(ref.get());
  await assertFails(ref.doc("sample_saw").get());
  await assertFails(ref.doc("sample_saw").set(validProductPayload(ALICE_UID)));
  await assertFails(ref.doc("sample_saw").delete());
});

test("Owner can list empty products subcollection and perform valid CRUD", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const productsRef = aliceDb.collection("users").doc(ALICE_UID).collection("products");

  // Empty list query succeeds (no existing() access in allow list)
  await assertSucceeds(productsRef.get());

  // Valid create matching Kotlin payload (no @DocumentId id field)
  await assertSucceeds(
    productsRef.doc("sample_saw").set(validProductPayload(ALICE_UID))
  );

  // Valid create with remote HTTP/HTTPS URL
  await assertSucceeds(
    productsRef.doc("prod_url").set(
      validProductPayload(ALICE_UID, {
        name: "مطرقة فولاذية",
        category: "hand_tools",
        priceDzd: 1800,
        presetImageKey: undefined,
        imageUrl: "https://example.com/hammer.jpg",
      })
    )
  );

  // Valid create with compressed Base64 JPEG data URI
  const sampleDataUri = "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRofHh0a";
  await assertSucceeds(
    productsRef.doc("prod_data").set(
      validProductPayload(ALICE_UID, {
        name: "أنبوب سباكة PPR",
        category: "plumbing",
        priceDzd: 650.5,
        inStock: false,
        presetImageKey: undefined,
        imageData: sampleDataUri,
      })
    )
  );

  // Valid partial update (preserves createdAt and userId)
  await assertSucceeds(
    productsRef.doc("sample_saw").update({
      name: "منشار كهربائي احترافي 2000 واط",
      priceDzd: 16900,
      inStock: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Valid list & get
  await assertSucceeds(productsRef.get());
  await assertSucceeds(productsRef.doc("sample_saw").get());

  // Valid delete
  await assertSucceeds(productsRef.doc("sample_saw").delete());
});

test("Cross-user access is strictly denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("products")
      .doc("bob_item")
      .set(validProductPayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobProducts = aliceDb.collection("users").doc(BOB_UID).collection("products");

  await assertFails(bobProducts.get());
  await assertFails(bobProducts.doc("bob_item").get());
  await assertFails(bobProducts.doc("bob_item").update({ name: "Hijacked" }));
  await assertFails(bobProducts.doc("bob_item").delete());
  await assertFails(
    bobProducts.doc("alice_injected").set(validProductPayload(ALICE_UID))
  );
});

test("Schema validation rejects invalid categories, ghost fields, future timestamps, negative prices, and ID injection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const productsRef = aliceDb.collection("users").doc(ALICE_UID).collection("products");

  // Ghost field / @DocumentId id field rejected
  await assertFails(
    productsRef.doc("bad_id_field").set(validProductPayload(ALICE_UID, { id: "bad_id_field" }))
  );
  await assertFails(
    productsRef.doc("bad_ghost").set(validProductPayload(ALICE_UID, { isVerified: true }))
  );

  // Invalid category rejected
  await assertFails(
    productsRef.doc("bad_cat").set(validProductPayload(ALICE_UID, { category: "electronics" }))
  );

  // Negative price rejected
  await assertFails(
    productsRef.doc("bad_price").set(validProductPayload(ALICE_UID, { priceDzd: -100 }))
  );

  // Empty name rejected
  await assertFails(
    productsRef.doc("bad_name").set(validProductPayload(ALICE_UID, { name: "" }))
  );

  // Future timestamp rejected
  await assertFails(
    productsRef.doc("bad_time").set(
      validProductPayload(ALICE_UID, {
        createdAt: new Date(Date.now() + 120000),
        updatedAt: new Date(Date.now() + 120000),
      })
    )
  );

  // Unsafe URL scheme rejected
  await assertFails(
    productsRef.doc("bad_url").set(
      validProductPayload(ALICE_UID, {
        imageUrl: "javascript:alert(1)",
      })
    )
  );

  // Invalid doc ID rejected
  await assertFails(
    productsRef.doc("invalid id with spaces!").set(validProductPayload(ALICE_UID))
  );

  // Immutable createdAt mutation rejected on update
  await assertSucceeds(productsRef.doc("valid_doc").set(validProductPayload(ALICE_UID)));
  await assertFails(
    productsRef.doc("valid_doc").update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Shadow update with unexpected field rejected
  await assertFails(
    productsRef.doc("valid_doc").update({
      adminOverride: true,
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Catalog seed metadata enforces owner isolation and schema", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("meta").doc("catalog_state").set({
      userId: ALICE_UID,
      seeded: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("meta").doc("catalog_state").get()
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("meta").doc("catalog_state").set({
      userId: ALICE_UID,
      seeded: true,
      extra: "nope",
      createdAt: now,
      updatedAt: now,
    })
  );
});
