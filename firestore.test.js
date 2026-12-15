const { initializeTestEnvironment, assertFails, assertSucceeds } = require('@firebase/rules-unit-testing');
const { describe, it, before, after } = require('node:test');
const fs = require('node:fs');

const PROJECT_ID = 'demo-no-project';
const ADMIN_EMAIL = 'hsaravanan.mks2409@gmail.com';
const nowTs = () => new Date(Date.now() - 1000);

let testEnv;

describe('VAYALX Firestore Security Rules — Permanent Role Lock, RBAC & Workflow Parity', () => {
  before(async () => {
    testEnv = await initializeTestEnvironment({
      projectId: PROJECT_ID,
      firestore: {
        rules: fs.readFileSync('firestore.rules', 'utf8'),
        host: '127.0.0.1',
        port: 8085,
      },
    });
    await testEnv.clearFirestore();
  });

  after(async () => {
    if (testEnv) {
      await testEnv.cleanup();
    }
  });

  const adminCtx = () =>
    testEnv.authenticatedContext('admin_uid_1', {
      email: ADMIN_EMAIL,
      email_verified: true,
    });
  const spoofedAdminUnverifiedCtx = () =>
    testEnv.authenticatedContext('spoof_admin_uid', {
      email: ADMIN_EMAIL,
      email_verified: false,
    });
  const farmerCtx = () =>
    testEnv.authenticatedContext('farmer_uid_1', {
      email: 'farmer1@vayalx.in',
      email_verified: true,
    });
  const farmer2Ctx = () =>
    testEnv.authenticatedContext('farmer_uid_2', {
      email: 'farmer2@vayalx.in',
      email_verified: true,
    });
  const customerCtx = () =>
    testEnv.authenticatedContext('customer_uid_1', {
      email: 'customer1@vayalx.in',
      email_verified: true,
    });
  const customer2Ctx = () =>
    testEnv.authenticatedContext('customer_uid_2', {
      email: 'customer2@vayalx.in',
      email_verified: true,
    });
  const partner1Ctx = () =>
    testEnv.authenticatedContext('partner_uid_1', {
      email: 'partner1@vayalx.in',
      email_verified: true,
    });
  const partner2Ctx = () =>
    testEnv.authenticatedContext('partner_uid_2', {
      email: 'partner2@vayalx.in',
      email_verified: true,
    });
  const unauthCtx = () => testEnv.unauthenticatedContext();

  // ==================== 1. UNAUTHENTICATED ACCESS DENIALS ====================
  it('1. Denies unauthenticated reads and writes across all core collections', async () => {
    const db = unauthCtx().firestore();
    await assertFails(db.collection('users').doc('farmer_uid_1').get());
    await assertFails(db.collection('products').where('status', '==', 'ACTIVE').get());
    await assertFails(db.collection('orders').get());
    await assertFails(db.collection('governmentSchemes').get());
    await assertFails(db.collection('auditLogs').get());
  });

  // ==================== 2. PUBLIC ADMIN BLOCK & PRE-AUTHORIZED ADMIN BOOTSTRAP ====================
  it('2. Blocks public ADMIN signup & unverified spoofed admin email; allows verified bootstrapped admin', async () => {
    const ts = nowTs();
    // Public user cannot register as ADMIN
    await assertFails(
      farmerCtx().firestore().collection('users').doc('farmer_uid_1').set({
        userId: 'farmer_uid_1',
        email: 'farmer1@vayalx.in',
        fullName: 'Public Hacker',
        phone: '9876543210',
        role: 'ADMIN',
        district: 'Thanjavur',
        verificationStatus: 'VERIFIED',
        createdAt: ts,
        updatedAt: ts,
      })
    );

    // Unverified spoofed email cannot register as ADMIN
    await assertFails(
      spoofedAdminUnverifiedCtx().firestore().collection('users').doc('spoof_admin_uid').set({
        userId: 'spoof_admin_uid',
        email: ADMIN_EMAIL,
        fullName: 'Unverified Spoofer',
        phone: '9876543210',
        role: 'ADMIN',
        district: 'Chennai',
        verificationStatus: 'VERIFIED',
        createdAt: ts,
        updatedAt: ts,
      })
    );

    // Pre-authorized verified admins (all 3 emails, case-insensitive) CAN register as ADMIN
    await assertSucceeds(
      adminCtx().firestore().collection('users').doc('admin_uid_1').set({
        userId: 'admin_uid_1',
        email: ADMIN_EMAIL,
        fullName: 'VAYALX Admin',
        phone: '9876543210',
        role: 'ADMIN',
        district: 'Chennai',
        verificationStatus: 'VERIFIED',
        createdAt: ts,
        updatedAt: ts,
      })
    );
    await assertSucceeds(
      testEnv.authenticatedContext('admin_uid_2', {
        email: 'Dhiyanesh.earth@gmail.com',
        email_verified: true,
      }).firestore().collection('users').doc('admin_uid_2').set({
        userId: 'admin_uid_2',
        email: 'Dhiyanesh.earth@gmail.com',
        fullName: 'Dhiyanesh Admin',
        phone: '9876543211',
        role: 'ADMIN',
        district: 'Chennai',
        verificationStatus: 'VERIFIED',
        createdAt: ts,
        updatedAt: ts,
      })
    );
    await assertSucceeds(
      testEnv.authenticatedContext('admin_uid_3', {
        email: 'pasupathiraja2019@gmail.com',
        email_verified: true,
      }).firestore().collection('users').doc('admin_uid_3').set({
        userId: 'admin_uid_3',
        email: 'pasupathiraja2019@gmail.com',
        fullName: 'Pasupathi Admin',
        phone: '9876543212',
        role: 'ADMIN',
        district: 'Chennai',
        verificationStatus: 'VERIFIED',
        createdAt: ts,
        updatedAt: ts,
      })
    );
    await assertSucceeds(
      testEnv.authenticatedContext('admin_uid_4', {
        email: 'yashmahesh1804@gmail.com',
        email_verified: true,
      }).firestore().collection('users').doc('admin_uid_4').set({
        userId: 'admin_uid_4',
        email: 'yashmahesh1804@gmail.com',
        fullName: 'Yash Mahesh Admin',
        phone: '9876543213',
        role: 'ADMIN',
        district: 'Chennai',
        verificationStatus: 'VERIFIED',
        createdAt: ts,
        updatedAt: ts,
      })
    );
  });

  // ==================== 3. FARMER PERMANENT OCCUPATION LOCK ====================
  it('3. Farmer registers permanently as FARMER; rejects role switches, account deletion, self-verification, and cross-role access', async () => {
    const ts = nowTs();
    const db = farmerCtx().firestore();

    // Cannot self-verify during signup
    await assertFails(
      db.collection('users').doc('farmer_uid_1').set({
        userId: 'farmer_uid_1',
        email: 'farmer1@vayalx.in',
        fullName: 'Selvam Natarajan',
        phone: '9842100001',
        role: 'FARMER',
        district: 'Thanjavur',
        verificationStatus: 'VERIFIED',
        createdAt: ts,
        updatedAt: ts,
      })
    );

    // Valid FARMER registration with PENDING verification
    await assertSucceeds(
      db.collection('users').doc('farmer_uid_1').set({
        userId: 'farmer_uid_1',
        email: 'farmer1@vayalx.in',
        fullName: 'Selvam Natarajan',
        phone: '9842100001',
        role: 'FARMER',
        district: 'Thanjavur',
        verificationStatus: 'PENDING',
        createdAt: ts,
        updatedAt: ts,
      })
    );

    // Farmer creates farmerProfile (verified must be false)
    await assertFails(
      db.collection('farmerProfiles').doc('farmer_uid_1').set({
        farmerId: 'farmer_uid_1',
        farmerName: 'Selvam Natarajan',
        farmName: 'Kaveri Delta Farm',
        district: 'Thanjavur',
        latitude: 10.787,
        longitude: 79.1378,
        soilType: 'ALLUVIAL',
        waterAvailability: 'ABUNDANT_CANAL',
        verified: true,
        status: 'ACTIVE',
        createdAt: ts,
        updatedAt: ts,
      })
    );
    await assertSucceeds(
      db.collection('farmerProfiles').doc('farmer_uid_1').set({
        farmerId: 'farmer_uid_1',
        farmerName: 'Selvam Natarajan',
        farmName: 'Kaveri Delta Farm',
        district: 'Thanjavur',
        latitude: 10.787,
        longitude: 79.1378,
        soilType: 'ALLUVIAL',
        waterAvailability: 'ABUNDANT_CANAL',
        verified: false,
        status: 'ACTIVE',
        createdAt: ts,
        updatedAt: ts,
      })
    );

    // PERMANENT LOCK: Cannot switch FARMER -> CUSTOMER, DELIVERY_PARTNER, or ADMIN
    await assertFails(db.collection('users').doc('farmer_uid_1').update({ role: 'CUSTOMER', updatedAt: nowTs() }));
    await assertFails(db.collection('users').doc('farmer_uid_1').update({ role: 'DELIVERY_PARTNER', updatedAt: nowTs() }));
    await assertFails(db.collection('users').doc('farmer_uid_1').update({ role: 'ADMIN', updatedAt: nowTs() }));

    // Cannot self-verify via update (neither account nor bank)
    await assertFails(db.collection('users').doc('farmer_uid_1').update({ verificationStatus: 'VERIFIED', updatedAt: nowTs() }));
    await assertFails(db.collection('users').doc('farmer_uid_1').update({ bankVerificationStatus: 'VERIFIED', updatedAt: nowTs() }));

    // Farmer CAN submit bank details + optional UPI ID (status PENDING) and profile updates
    await assertSucceeds(
      db.collection('users').doc('farmer_uid_1').update({
        fullName: 'Selvam N.',
        phone: '9842100009',
        district: 'Thanjavur',
        bankAccountHolderName: 'Selvam Natarajan',
        bankName: 'State Bank of India',
        bankAccountNumber: '123456789012',
        bankIfscCode: 'SBIN0001234',
        bankUpiId: 'selvam@oksbi',
        bankVerificationStatus: 'PENDING',
        updatedAt: nowTs(),
      })
    );

    // Cross-role denial: Farmer cannot access Customer cart, cannot list all users, cannot read auditLogs
    await assertFails(db.collection('users').doc('farmer_uid_1').collection('cartItems').get());
    await assertFails(db.collection('users').get());
    await assertFails(db.collection('auditLogs').get());

    // Unverified Farmer cannot spoof farmerVerified=true or featured=true on product
    await assertFails(
      db.collection('products').doc('prod_spoof').set({
        farmerId: 'farmer_uid_1',
        farmerName: 'Selvam N.',
        farmerVerified: true,
        name: 'Ponni Rice',
        category: 'GRAINS',
        pricePerKg: 68,
        availableKg: 100,
        description: 'Fresh harvest',
        district: 'Thanjavur',
        seasonal: true,
        featured: false,
        status: 'ACTIVE',
        createdAt: ts,
        updatedAt: ts,
      })
    );

    // Valid Farmer product creation (matches VayalxRepository.saveFarmerProduct)
    await assertSucceeds(
      db.collection('products').doc('prod_ponni_1').set({
        farmerId: 'farmer_uid_1',
        farmerName: 'Selvam N.',
        farmerVerified: false,
        name: 'Ponni Rice',
        category: 'GRAINS',
        pricePerKg: 68,
        availableKg: 100,
        description: 'Fresh Delta harvest',
        district: 'Thanjavur',
        seasonal: true,
        featured: false,
        status: 'ACTIVE',
        createdAt: ts,
        updatedAt: ts,
      })
    );

    // Register Farmer 2 too for isolation checks
    await assertSucceeds(
      farmer2Ctx().firestore().collection('users').doc('farmer_uid_2').set({
        userId: 'farmer_uid_2',
        email: 'farmer2@vayalx.in',
        fullName: 'Murugan K',
        phone: '9842100002',
        role: 'FARMER',
        district: 'Madurai',
        verificationStatus: 'PENDING',
        createdAt: ts,
        updatedAt: ts,
      })
    );
    // Farmer 2 cannot modify or delete Farmer 1's product
    await assertFails(
      farmer2Ctx().firestore().collection('products').doc('prod_ponni_1').update({
        pricePerKg: 10,
        updatedAt: nowTs(),
      })
    );
    await assertFails(farmer2Ctx().firestore().collection('products').doc('prod_ponni_1').delete());
  });

  // ==================== 4. GOVERNMENT SCHEMES STRICTLY VERIFIED-FARMER + ADMIN ONLY ====================
  it('4. Restricts governmentSchemes strictly to Verified Farmers and Admins', async () => {
    const ts = nowTs();
    const adminDb = adminCtx().firestore();

    // Admin seeds official scheme
    await assertSucceeds(
      adminDb.collection('governmentSchemes').doc('pm_kisan').set({
        nameEn: 'PM-KISAN Samman Nidhi',
        nameTa: 'பிரதம மந்திரி கிசான் சம்மான் நிதி',
        level: 'CENTRAL',
        description: 'Direct income support of ₹6,000 per year in three installments.',
        eligibility: 'Landholding farmer families subject to scheme exclusions.',
        benefits: '₹6,000/year via DBT to Aadhaar-seeded bank account.',
        requiredDocuments: 'Aadhaar, Land records, Bank passbook',
        applicationInstructions: 'Register on official portal or CSC.',
        officialWebsite: 'https://pmkisan.gov.in',
        sourceDepartment: 'Ministry of Agriculture & Farmers Welfare',
        lastVerifiedDate: '2026-01',
        updatedAt: ts,
      })
    );

    // Unverified Farmer CANNOT read governmentSchemes
    await assertFails(farmerCtx().firestore().collection('governmentSchemes').get());
    await assertFails(farmerCtx().firestore().collection('governmentSchemes').doc('pm_kisan').get());

    // Admin verifies Farmer 1 (matches VayalxRepository.adminUpdateVerification)
    await assertSucceeds(
      adminDb.collection('users').doc('farmer_uid_1').update({
        verificationStatus: 'VERIFIED',
        updatedAt: nowTs(),
      })
    );
    await assertSucceeds(
      adminDb.collection('farmerProfiles').doc('farmer_uid_1').update({
        verified: true,
        updatedAt: nowTs(),
      })
    );

    // Verified Farmer CAN read governmentSchemes, but CANNOT write/delete them
    await assertSucceeds(farmerCtx().firestore().collection('governmentSchemes').get());
    await assertFails(
      farmerCtx().firestore().collection('governmentSchemes').doc('pm_kisan').delete()
    );

    // Admin cannot silently change user role during verification update
    await assertFails(
      adminDb.collection('users').doc('farmer_uid_1').update({
        role: 'CUSTOMER',
        verificationStatus: 'VERIFIED',
        updatedAt: nowTs(),
      })
    );
  });

  // ==================== 5. CUSTOMER PERMANENT OCCUPATION LOCK & ORDER FLOW ====================
  it('5. Customer permanent lock, whole-kg cart, honest payment status, and cross-role denials', async () => {
    const ts = nowTs();
    const custDb = customerCtx().firestore();

    // Register Customer 1 & Customer 2
    await assertSucceeds(
      custDb.collection('users').doc('customer_uid_1').set({
        userId: 'customer_uid_1',
        email: 'customer1@vayalx.in',
        fullName: 'Ananya Sundaram',
        phone: '9840100001',
        role: 'CUSTOMER',
        district: 'Chennai',
        verificationStatus: 'VERIFIED',
        createdAt: ts,
        updatedAt: ts,
      })
    );
    await assertSucceeds(
      customer2Ctx().firestore().collection('users').doc('customer_uid_2').set({
        userId: 'customer_uid_2',
        email: 'customer2@vayalx.in',
        fullName: 'Karthik Raj',
        phone: '9840100002',
        role: 'CUSTOMER',
        district: 'Coimbatore',
        verificationStatus: 'VERIFIED',
        createdAt: ts,
        updatedAt: ts,
      })
    );

    // PERMANENT LOCK: Customer cannot switch to FARMER, DELIVERY_PARTNER, or ADMIN
    await assertFails(custDb.collection('users').doc('customer_uid_1').update({ role: 'FARMER', updatedAt: nowTs() }));
    await assertFails(custDb.collection('users').doc('customer_uid_1').update({ role: 'DELIVERY_PARTNER', updatedAt: nowTs() }));
    await assertFails(custDb.collection('users').doc('customer_uid_1').update({ role: 'ADMIN', updatedAt: nowTs() }));

    // Customer CANNOT read governmentSchemes or create products
    await assertFails(custDb.collection('governmentSchemes').get());
    await assertFails(
      custDb.collection('products').doc('cust_illegal_prod').set({
        farmerId: 'customer_uid_1',
        farmerName: 'Ananya Sundaram',
        farmerVerified: false,
        name: 'Fake Crop',
        category: 'GRAINS',
        pricePerKg: 50,
        availableKg: 10,
        description: 'Unauthorized',
        district: 'Chennai',
        seasonal: false,
        featured: false,
        status: 'ACTIVE',
        createdAt: ts,
        updatedAt: ts,
      })
    );

    // Cart enforces whole-kg integer >= 1 (decimal & 0 rejected)
    await assertFails(
      custDb.collection('users').doc('customer_uid_1').collection('cartItems').doc('prod_ponni_1').set({
        productId: 'prod_ponni_1',
        farmerId: 'farmer_uid_1',
        farmerName: 'Selvam N.',
        productName: 'Ponni Rice',
        pricePerKg: 68,
        quantityKg: 1.5,
        district: 'Thanjavur',
        updatedAt: ts,
      })
    );
    await assertFails(
      custDb.collection('users').doc('customer_uid_1').collection('cartItems').doc('prod_ponni_1').set({
        productId: 'prod_ponni_1',
        farmerId: 'farmer_uid_1',
        farmerName: 'Selvam N.',
        productName: 'Ponni Rice',
        pricePerKg: 68,
        quantityKg: 0,
        district: 'Thanjavur',
        updatedAt: ts,
      })
    );
    await assertSucceeds(
      custDb.collection('users').doc('customer_uid_1').collection('cartItems').doc('prod_ponni_1').set({
        productId: 'prod_ponni_1',
        farmerId: 'farmer_uid_1',
        farmerName: 'Selvam N.',
        productName: 'Ponni Rice',
        pricePerKg: 68,
        quantityKg: 4,
        district: 'Thanjavur',
        updatedAt: ts,
      })
    );

    // Customer 1 private address isolated from Customer 2
    await assertSucceeds(
      custDb.collection('users').doc('customer_uid_1').collection('private').doc('addresses').set({
        kind: 'ADDRESSES',
        primaryValue: '14 Anna Salai, Teynampet, Chennai 600018',
        updatedAt: ts,
      })
    );
    await assertFails(
      customer2Ctx().firestore().collection('users').doc('customer_uid_1').collection('private').doc('addresses').get()
    );

    // Customer CANNOT forge CAPTURED on order or payment
    await assertFails(
      custDb.collection('orders').doc('order_spoof').set({
        customerId: 'customer_uid_1',
        customerName: 'Ananya Sundaram',
        deliveryAddress: '14 Anna Salai, Chennai',
        district: 'Chennai',
        farmerIds: ['farmer_uid_1'],
        totalProductSubtotal: 272,
        totalDeliveryAllocation: 4.0,
        platformFeePercent: 2.0,
        platformFeeAmount: 5.44,
        grandTotal: 281.44,
        paymentStatus: 'CAPTURED',
        orderStatus: 'AWAITING_FARMER',
        settlementStatus: 'NOT_ELIGIBLE',
        customerReceiptConfirmed: false,
        createdAt: ts,
        updatedAt: ts,
      })
    );

    // Non-UPI payment methods (COD, CARD, NET_BANKING, CASH) are strictly REJECTED by Firestore rules
    for (const badMethod of ['COD', 'CASH', 'CARD', 'NET_BANKING']) {
      await assertFails(
        custDb.collection('payments').doc(`pay_bad_${badMethod}`).set({
          orderId: 'order_1',
          customerId: 'customer_uid_1',
          amount: 281.44,
          currency: 'INR',
          gatewayProvider: 'RAZORPAY',
          paymentMethod: badMethod,
          payerInstrumentSummary: badMethod,
          billingPhone: '+919840100001',
          billingEmail: 'customer1@vayalx.in',
          status: 'CREATED',
          verificationNote: 'Attempted non-UPI',
          createdAt: ts,
          updatedAt: ts,
        })
      );
    }

    // Valid Order + UPI-Only Payment + SettlementReviewRequest + FarmerOrderGroup + Ledger
    await assertSucceeds(
      custDb.collection('products').doc('prod_ponni_1').update({
        availableKg: 96,
        updatedAt: nowTs(),
      })
    );
    await assertSucceeds(
      custDb.collection('orders').doc('order_1').set({
        customerId: 'customer_uid_1',
        customerName: 'Ananya Sundaram',
        deliveryAddress: '14 Anna Salai, Chennai',
        district: 'Chennai',
        farmerIds: ['farmer_uid_1'],
        totalProductSubtotal: 272,
        totalDeliveryAllocation: 4.0,
        platformFeePercent: 2.0,
        platformFeeAmount: 5.44,
        grandTotal: 281.44,
        paymentStatus: 'CREATED',
        orderStatus: 'AWAITING_FARMER',
        settlementStatus: 'NOT_ELIGIBLE',
        customerReceiptConfirmed: false,
        deliveryVerifiedByAdmin: false,
        disputeStatus: 'NONE',
        createdAt: ts,
        updatedAt: ts,
      })
    );
    await assertSucceeds(
      custDb.collection('payments').doc('pay_1').set({
        orderId: 'order_1',
        customerId: 'customer_uid_1',
        amount: 281.44,
        currency: 'INR',
        gatewayProvider: 'RAZORPAY',
        paymentMethod: 'UPI',
        payerInstrumentSummary: 'UPI · ananya@okicici',
        billingPhone: '+919840100001',
        billingEmail: 'customer1@vayalx.in',
        status: 'CREATED',
        verificationNote: 'Awaiting verified UPI gateway capture',
        createdAt: ts,
        updatedAt: ts,
      })
    );
    await assertSucceeds(
      custDb.collection('settlementRequests').doc('order_1').set({
        orderId: 'order_1',
        paymentId: 'pay_1',
        customerId: 'customer_uid_1',
        customerName: 'Ananya Sundaram',
        farmerIds: ['farmer_uid_1'],
        deliveryPartnerIds: [],
        paymentStatus: 'CREATED',
        orderStatus: 'AWAITING_FARMER',
        deliveryStatus: 'WAITING_FOR_ASSIGNMENT',
        customerReceiptConfirmed: false,
        deliveryVerifiedByAdmin: false,
        farmerAllocation: 272,
        deliveryAllocation: 4.0,
        platformFeePercent: 2.0,
        platformFeeAmount: 5.44,
        grandTotal: 281.44,
        refundDisputeStatus: 'NONE',
        settlementStatus: 'NOT_ELIGIBLE',
        transferStatus: 'NOT_ELIGIBLE',
        idempotencyKey: 'vayalx_settle_order_1',
        createdAt: ts,
        updatedAt: ts,
      })
    );
    await assertSucceeds(
      custDb.collection('farmerOrderGroups').doc('group_1').set({
        orderId: 'order_1',
        farmerId: 'farmer_uid_1',
        farmerName: 'Selvam N.',
        customerId: 'customer_uid_1',
        customerName: 'Ananya Sundaram',
        district: 'Thanjavur',
        deliveryAddress: '14 Anna Salai, Chennai',
        itemsSummary: 'Ponni Rice (4 kg @ ₹68.0)',
        totalKg: 4,
        appliedRatePerKg: 1.0,
        deliveryAllocation: 4.0,
        productSubtotal: 272,
        groupStatus: 'PENDING',
        createdAt: ts,
        updatedAt: ts,
      })
    );
    // Customers CANNOT self-create immutable financial ledger entries (Admin/controlled settlement only)
    await assertFails(
      custDb.collection('ledgerEntries').doc('ledger_spoof_cust').set({
        orderId: 'order_1',
        groupId: 'group_1',
        entryType: 'PRODUCT_SUBTOTAL',
        payerId: 'customer_uid_1',
        beneficiaryId: 'farmer_uid_1',
        amount: 272,
        createdAt: ts,
      })
    );
    await assertSucceeds(
      adminCtx().firestore().collection('ledgerEntries').doc('ledger_1').set({
        orderId: 'order_1',
        groupId: 'group_1',
        entryType: 'PRODUCT_SUBTOTAL',
        payerId: 'customer_uid_1',
        beneficiaryId: 'farmer_uid_1',
        amount: 272,
        createdAt: ts,
      })
    );
    await assertSucceeds(
      adminCtx().firestore().collection('ledgerEntries').doc('ledger_fee_1').set({
        orderId: 'order_1',
        groupId: 'order_1',
        entryType: 'PLATFORM_FEE',
        payerId: 'customer_uid_1',
        beneficiaryId: 'VAYALX_PLATFORM',
        amount: 5.44,
        createdAt: ts,
      })
    );

    // Ledger entries are strictly immutable (no update or delete even by admin)
    await assertFails(adminCtx().firestore().collection('ledgerEntries').doc('ledger_1').update({ amount: 1 }));
    await assertFails(adminCtx().firestore().collection('ledgerEntries').doc('ledger_1').delete());
    await assertFails(custDb.collection('ledgerEntries').doc('ledger_1').delete());

    // Customer 2 cannot read Customer 1's orders; unfiltered list query fails
    await assertFails(customer2Ctx().firestore().collection('orders').doc('order_1').get());
    await assertFails(custDb.collection('orders').get());
    await assertSucceeds(custDb.collection('orders').where('customerId', '==', 'customer_uid_1').get());
  });

  // ==================== 6. DELIVERY PARTNER LOCK, ATOMIC CLAIM & 7-STAGE PIPELINE ====================
  it('6. Delivery Partner lock, atomic single-partner claiming, 7-stage progression, and terminal lock', async () => {
    const ts = nowTs();
    const p1Db = partner1Ctx().firestore();
    const p2Db = partner2Ctx().firestore();
    const farmerDb = farmerCtx().firestore();

    // Register Partner 1 & Partner 2
    await assertSucceeds(
      p1Db.collection('users').doc('partner_uid_1').set({
        userId: 'partner_uid_1',
        email: 'partner1@vayalx.in',
        fullName: 'Vignesh Kumar',
        phone: '9843100001',
        role: 'DELIVERY_PARTNER',
        district: 'Thanjavur',
        verificationStatus: 'PENDING',
        createdAt: ts,
        updatedAt: ts,
      })
    );
    await assertSucceeds(
      p2Db.collection('users').doc('partner_uid_2').set({
        userId: 'partner_uid_2',
        email: 'partner2@vayalx.in',
        fullName: 'Senthil Rajan',
        phone: '9843100002',
        role: 'DELIVERY_PARTNER',
        district: 'Thanjavur',
        verificationStatus: 'PENDING',
        createdAt: ts,
        updatedAt: ts,
      })
    );

    // PERMANENT LOCK: Delivery Partner cannot switch roles or read governmentSchemes
    await assertFails(p1Db.collection('users').doc('partner_uid_1').update({ role: 'FARMER', updatedAt: nowTs() }));
    await assertFails(p1Db.collection('users').doc('partner_uid_1').update({ role: 'CUSTOMER', updatedAt: nowTs() }));
    await assertFails(p1Db.collection('users').doc('partner_uid_1').update({ role: 'ADMIN', updatedAt: nowTs() }));
    await assertFails(p1Db.collection('governmentSchemes').get());

    // Delivery Partner CAN submit payout bank account + UPI (PENDING) for Admin verification, cannot self-verify
    await assertFails(p1Db.collection('users').doc('partner_uid_1').update({ bankVerificationStatus: 'VERIFIED', updatedAt: nowTs() }));
    await assertSucceeds(
      p1Db.collection('users').doc('partner_uid_1').update({
        bankAccountHolderName: 'Vignesh Kumar',
        bankName: 'Indian Bank',
        bankAccountNumber: '987654321098',
        bankIfscCode: 'IDIB000T001',
        bankUpiId: 'vignesh@okaxis',
        bankVerificationStatus: 'PENDING',
        updatedAt: nowTs(),
      })
    );

    // Farmer advances group PENDING -> ACCEPTED -> PREPARING -> READY_FOR_PICKUP and creates deliveryAssignment
    await assertSucceeds(
      farmerDb.collection('farmerOrderGroups').doc('group_1').update({ groupStatus: 'ACCEPTED', updatedAt: nowTs() })
    );
    await assertSucceeds(
      farmerDb.collection('farmerOrderGroups').doc('group_1').update({ groupStatus: 'PREPARING', updatedAt: nowTs() })
    );
    await assertSucceeds(
      farmerDb.collection('deliveryAssignments').doc('assign_1').set({
        orderId: 'order_1',
        groupId: 'group_1',
        farmerId: 'farmer_uid_1',
        farmerName: 'Selvam N.',
        pickupDistrict: 'Thanjavur',
        customerId: 'customer_uid_1',
        customerName: 'Ananya Sundaram',
        dropAddress: '14 Anna Salai, Chennai',
        totalKg: 4,
        deliveryAllocation: 4.0,
        assignedPartnerId: '',
        assignedPartnerName: '',
        status: 'WAITING_FOR_ASSIGNMENT',
        timeline: ['WAITING_FOR_ASSIGNMENT · init'],
        createdAt: ts,
        updatedAt: ts,
      })
    );
    await assertSucceeds(
      farmerDb.collection('farmerOrderGroups').doc('group_1').update({
        groupStatus: 'READY_FOR_PICKUP',
        deliveryAssignmentId: 'assign_1',
        updatedAt: nowTs(),
      })
    );

    // Partner 1 lists available WAITING_FOR_ASSIGNMENT jobs (matches observeAvailableDeliveryAssignments)
    await assertSucceeds(
      p1Db.collection('deliveryAssignments').where('status', '==', 'WAITING_FOR_ASSIGNMENT').get()
    );

    // Partner 1 claims assignment atomically
    await assertSucceeds(
      p1Db.collection('deliveryAssignments').doc('assign_1').update({
        assignedPartnerId: 'partner_uid_1',
        assignedPartnerName: 'Vignesh Kumar',
        status: 'ACCEPTED',
        timeline: ['WAITING_FOR_ASSIGNMENT · init', 'ACCEPTED by Vignesh Kumar'],
        updatedAt: nowTs(),
      })
    );

    // SECOND PARTNER REJECTED from claiming or reading already-assigned job!
    await assertFails(
      p2Db.collection('deliveryAssignments').doc('assign_1').update({
        assignedPartnerId: 'partner_uid_2',
        assignedPartnerName: 'Senthil Rajan',
        status: 'ACCEPTED',
        timeline: ['Hijack'],
        updatedAt: nowTs(),
      })
    );
    await assertFails(p2Db.collection('deliveryAssignments').doc('assign_1').get());
    await assertFails(
      p2Db.collection('farmerOrderGroups').doc('group_1').update({ groupStatus: 'PICKED_UP', updatedAt: nowTs() })
    );

    // Partner 1 progresses through 7-stage pipeline: REACHED_FARMER -> PICKED_UP -> OUT_FOR_DELIVERY -> DELIVERED
    await assertSucceeds(
      p1Db.collection('deliveryAssignments').doc('assign_1').update({
        status: 'REACHED_FARMER',
        timeline: ['WAITING_FOR_ASSIGNMENT · init', 'ACCEPTED', 'REACHED_FARMER'],
        updatedAt: nowTs(),
      })
    );
    await assertSucceeds(
      p1Db.collection('deliveryAssignments').doc('assign_1').update({
        status: 'PICKED_UP',
        timeline: ['WAITING_FOR_ASSIGNMENT · init', 'ACCEPTED', 'REACHED_FARMER', 'PICKED_UP'],
        updatedAt: nowTs(),
      })
    );
    await assertSucceeds(
      p1Db.collection('farmerOrderGroups').doc('group_1').update({ groupStatus: 'PICKED_UP', updatedAt: nowTs() })
    );
    await assertSucceeds(
      p1Db.collection('deliveryAssignments').doc('assign_1').update({
        status: 'OUT_FOR_DELIVERY',
        timeline: ['WAITING_FOR_ASSIGNMENT · init', 'ACCEPTED', 'REACHED_FARMER', 'PICKED_UP', 'OUT_FOR_DELIVERY'],
        updatedAt: nowTs(),
      })
    );
    await assertSucceeds(
      p1Db.collection('deliveryAssignments').doc('assign_1').update({
        status: 'DELIVERED',
        timeline: ['WAITING_FOR_ASSIGNMENT · init', 'ACCEPTED', 'REACHED_FARMER', 'PICKED_UP', 'OUT_FOR_DELIVERY', 'DELIVERED'],
        updatedAt: nowTs(),
      })
    );
    await assertSucceeds(
      p1Db.collection('farmerOrderGroups').doc('group_1').update({ groupStatus: 'COMPLETED', updatedAt: nowTs() })
    );
    // Partner cannot unilaterally create settlements (controlled settlement requires Admin review & approval!)
    await assertFails(
      p1Db.collection('settlements').doc('settle_partner_1').set({
        orderId: 'order_1',
        groupId: 'group_1',
        recipientId: 'partner_uid_1',
        recipientRole: 'DELIVERY_PARTNER',
        amount: 4.0,
        status: 'SETTLED',
        referenceNote: 'Unauthorized self-settlement',
        createdAt: ts,
        updatedAt: ts,
      })
    );

    // TERMINAL STATE LOCK: DELIVERED assignment cannot be mutated by delivery partner
    await assertFails(
      p1Db.collection('deliveryAssignments').doc('assign_1').update({
        status: 'FAILED',
        timeline: ['Tamper'],
        updatedAt: nowTs(),
      })
    );
  });

  // ==================== 6B. LIVE DELIVERY GPS TRACKING SECURITY RULES ====================
  it('6b. Enforces strict role-scoped access, coordinate validation, and terminal lock on liveTracking', async () => {
    const ts = nowTs();
    const farmerDb = farmerCtx().firestore();
    const custDb = customerCtx().firestore();
    const p1Db = partner1Ctx().firestore();
    const p2Db = partner2Ctx().firestore();
    const adminDb = adminCtx().firestore();

    // Farmer creates a fresh delivery assignment with confirmed pickup & drop coordinates
    await assertSucceeds(
      farmerDb.collection('deliveryAssignments').doc('assign_live_1').set({
        orderId: 'order_1',
        groupId: 'group_1',
        farmerId: 'farmer_uid_1',
        farmerName: 'Selvam N.',
        pickupDistrict: 'Thanjavur',
        pickupLatitude: 10.7870,
        pickupLongitude: 79.1378,
        customerId: 'customer_uid_1',
        customerName: 'Ananya Sundaram',
        dropAddress: '14 Anna Salai, Chennai',
        dropLatitude: 13.0604,
        dropLongitude: 80.2496,
        totalKg: 4,
        deliveryAllocation: 4.0,
        assignedPartnerId: '',
        assignedPartnerName: '',
        status: 'WAITING_FOR_ASSIGNMENT',
        timeline: ['WAITING_FOR_ASSIGNMENT · init'],
        createdAt: ts,
        updatedAt: ts,
      })
    );

    // Unassigned partner CANNOT create liveTracking while WAITING_FOR_ASSIGNMENT
    await assertFails(
      p1Db.collection('liveTracking').doc('assign_live_1').set({
        assignmentId: 'assign_live_1',
        orderId: 'order_1',
        farmerId: 'farmer_uid_1',
        customerId: 'customer_uid_1',
        partnerId: 'partner_uid_1',
        partnerName: 'Vignesh Kumar',
        deliveryStatus: 'WAITING_FOR_ASSIGNMENT',
        latitude: 10.7875,
        longitude: 79.1380,
        accuracyMeters: 8.5,
        speedMps: 4.2,
        bearingDegrees: 90.0,
        provider: 'gps',
        active: true,
        updatedAtMs: 1750000000000,
        updatedAt: ts,
      })
    );

    // Partner 1 claims assign_live_1 -> ACCEPTED
    await assertSucceeds(
      p1Db.collection('deliveryAssignments').doc('assign_live_1').update({
        assignedPartnerId: 'partner_uid_1',
        assignedPartnerName: 'Vignesh Kumar',
        status: 'ACCEPTED',
        timeline: ['WAITING_FOR_ASSIGNMENT · init', 'ACCEPTED by Vignesh Kumar'],
        updatedAt: nowTs(),
      })
    );

    // Invalid coordinates (0,0) or out-of-range latitude are REJECTED
    await assertFails(
      p1Db.collection('liveTracking').doc('assign_live_1').set({
        assignmentId: 'assign_live_1',
        orderId: 'order_1',
        farmerId: 'farmer_uid_1',
        customerId: 'customer_uid_1',
        partnerId: 'partner_uid_1',
        partnerName: 'Vignesh Kumar',
        deliveryStatus: 'ACCEPTED',
        latitude: 0.0,
        longitude: 0.0,
        accuracyMeters: 10.0,
        speedMps: 0.0,
        bearingDegrees: 0.0,
        provider: 'gps',
        active: true,
        updatedAtMs: 1750000000000,
        updatedAt: ts,
      })
    );
    await assertFails(
      p1Db.collection('liveTracking').doc('assign_live_1').set({
        assignmentId: 'assign_live_1',
        orderId: 'order_1',
        farmerId: 'farmer_uid_1',
        customerId: 'customer_uid_1',
        partnerId: 'partner_uid_1',
        partnerName: 'Vignesh Kumar',
        deliveryStatus: 'ACCEPTED',
        latitude: 95.0,
        longitude: 79.1380,
        accuracyMeters: 10.0,
        speedMps: 0.0,
        bearingDegrees: 0.0,
        provider: 'gps',
        active: true,
        updatedAtMs: 1750000000000,
        updatedAt: ts,
      })
    );

    // Customer, Farmer, and unrelated Partner 2 CANNOT write partner GPS coordinates
    const validLiveDoc = {
      assignmentId: 'assign_live_1',
      orderId: 'order_1',
      farmerId: 'farmer_uid_1',
      customerId: 'customer_uid_1',
      partnerId: 'partner_uid_1',
      partnerName: 'Vignesh Kumar',
      deliveryStatus: 'OUT_FOR_DELIVERY',
      latitude: 10.7881,
      longitude: 79.1392,
      accuracyMeters: 7.2,
      speedMps: 8.5,
      bearingDegrees: 42.0,
      provider: 'gps',
      etaMinutes: 28,
      remainingDistanceMeters: 11200.0,
      active: true,
      updatedAtMs: 1750000001000,
      updatedAt: ts,
    };
    await assertFails(custDb.collection('liveTracking').doc('assign_live_1').set(validLiveDoc));
    await assertFails(farmerDb.collection('liveTracking').doc('assign_live_1').set(validLiveDoc));
    await assertFails(p2Db.collection('liveTracking').doc('assign_live_1').set(validLiveDoc));

    // Assigned Partner 1 CAN create live GPS document
    await assertSucceeds(p1Db.collection('liveTracking').doc('assign_live_1').set(validLiveDoc));

    // Assigned Partner 1, Farmer 1, Customer 1, and Admin CAN read liveTracking/{assignmentId}
    await assertSucceeds(p1Db.collection('liveTracking').doc('assign_live_1').get());
    await assertSucceeds(farmerDb.collection('liveTracking').doc('assign_live_1').get());
    await assertSucceeds(custDb.collection('liveTracking').doc('assign_live_1').get());
    await assertSucceeds(adminDb.collection('liveTracking').doc('assign_live_1').get());

    // Unrelated Partner 2, Farmer 2, Customer 2 CANNOT read liveTracking/{assignmentId}
    await assertFails(p2Db.collection('liveTracking').doc('assign_live_1').get());
    await assertFails(farmer2Ctx().firestore().collection('liveTracking').doc('assign_live_1').get());
    await assertFails(customer2Ctx().firestore().collection('liveTracking').doc('assign_live_1').get());

    // Assigned Partner 1 CAN update GPS coordinates while active
    await assertSucceeds(
      p1Db.collection('liveTracking').doc('assign_live_1').update({
        latitude: 10.7915,
        longitude: 79.1440,
        etaMinutes: 24,
        remainingDistanceMeters: 9800.0,
        updatedAtMs: 1750000015000,
        updatedAt: nowTs(),
      })
    );

    // Assigned Partner 1 stops tracking on DELIVERED -> active: false
    await assertSucceeds(
      p1Db.collection('liveTracking').doc('assign_live_1').update({
        deliveryStatus: 'DELIVERED',
        active: false,
        updatedAtMs: 1750000090000,
        updatedAt: nowTs(),
      })
    );

    // Once active == false and terminal (DELIVERED), further coordinate writes are BLOCKED
    await assertFails(
      p1Db.collection('liveTracking').doc('assign_live_1').update({
        latitude: 10.7999,
        longitude: 79.1555,
        active: true,
        updatedAtMs: 1750000100000,
        updatedAt: nowTs(),
      })
    );
  });

  // ==================== 7. CONTROLLED SETTLEMENT APPROVAL, PLATFORM FEE BOUNDS & AUDIT LOGS ====================
  it('7. Enforces 1-3% platformConfig bounds, controlled settlement review guards, immutable allocations, and audit logs', async () => {
    const ts = nowTs();
    const adminDb = adminCtx().firestore();
    const custDb = customerCtx().firestore();

    // Platform fee configuration: Admin only, strictly 1.0%–3.0%
    await assertFails(
      custDb.collection('platformConfig').doc('pricing').set({
        platformFeePercent: 2.0,
        updatedAt: ts,
      })
    );
    await assertFails(
      adminDb.collection('platformConfig').doc('pricing').set({
        platformFeePercent: 0.5,
        updatedAt: ts,
      })
    );
    await assertFails(
      adminDb.collection('platformConfig').doc('pricing').set({
        platformFeePercent: 3.5,
        updatedAt: ts,
      })
    );
    await assertSucceeds(
      adminDb.collection('platformConfig').doc('pricing').set({
        platformFeePercent: 2.5,
        updatedByAdminEmail: ADMIN_EMAIL,
        updatedAt: ts,
      })
    );

    await assertSucceeds(
      adminDb.collection('auditLogs').doc('audit_1').set({
        actorId: 'admin_uid_1',
        actorEmail: ADMIN_EMAIL,
        action: 'UPDATE_PLATFORM_FEE',
        targetCollection: 'platformConfig',
        targetId: 'pricing',
        summary: 'Updated VAYALX platform fee to 2.5%',
        createdAt: ts,
      })
    );

    // Audit logs cannot be modified or deleted even by Admin
    await assertFails(adminDb.collection('auditLogs').doc('audit_1').update({ summary: 'Edited' }));
    await assertFails(adminDb.collection('auditLogs').doc('audit_1').delete());

    // Admin CANNOT approve settlement while payment is NOT CAPTURED or delivery is unconfirmed
    await assertFails(
      adminDb.collection('settlementRequests').doc('order_1').update({
        settlementStatus: 'APPROVED',
        reviewedByAdminEmail: ADMIN_EMAIL,
        decisionReason: 'Attempting to bypass unpaid guard',
        updatedAt: nowTs(),
      })
    );

    // Admin CANNOT tamper with financial allocation amounts on settlementRequests
    await assertFails(
      adminDb.collection('settlementRequests').doc('order_1').update({
        farmerAllocation: 100.0,
        updatedAt: nowTs(),
      })
    );

    // Simulate verified UPI payment capture + delivery completion + admin delivery verification
    await assertSucceeds(
      adminDb.collection('payments').doc('pay_1').update({
        status: 'CAPTURED',
        verificationNote: 'Gateway webhook confirmed UPI capture',
        updatedAt: nowTs(),
      })
    );
    await assertSucceeds(
      adminDb.collection('settlementRequests').doc('order_1').update({
        paymentStatus: 'CAPTURED',
        orderStatus: 'DELIVERED',
        deliveryStatus: 'DELIVERED',
        deliveryVerifiedByAdmin: true,
        settlementStatus: 'AWAITING_ADMIN_REVIEW',
        updatedAt: nowTs(),
      })
    );

    // Admin CANNOT approve without a valid recorded reason (>= 5 chars)
    await assertFails(
      adminDb.collection('settlementRequests').doc('order_1').update({
        settlementStatus: 'APPROVED',
        reviewedByAdminEmail: ADMIN_EMAIL,
        decisionReason: 'ok',
        updatedAt: nowTs(),
      })
    );

    // Admin CAN approve release with recorded reason once CAPTURED + DELIVERED + receipt verified + no dispute
    await assertSucceeds(
      adminDb.collection('settlementRequests').doc('order_1').update({
        settlementStatus: 'TRANSFER_INITIATED',
        transferStatus: 'TRANSFER_INITIATED',
        gatewayTransferId: 'trf_route_batch_001',
        reviewedByAdminEmail: ADMIN_EMAIL,
        decisionReason: 'Verified UPI capture and customer delivery confirmation',
        updatedAt: nowTs(),
      })
    );

    // Duplicate approval/transfer is BLOCKED once already TRANSFER_INITIATED
    await assertFails(
      adminDb.collection('settlementRequests').doc('order_1').update({
        settlementStatus: 'APPROVED',
        reviewedByAdminEmail: ADMIN_EMAIL,
        decisionReason: 'Duplicate release attempt',
        updatedAt: nowTs(),
      })
    );

    // Admin can verify Farmer's bank account, create Route settlement record, and moderate products
    await assertSucceeds(
      adminDb.collection('users').doc('farmer_uid_1').update({
        bankVerificationStatus: 'VERIFIED',
        updatedAt: nowTs(),
      })
    );
    await assertSucceeds(
      adminDb.collection('settlements').doc('settle_admin_route_1').set({
        orderId: 'order_1',
        groupId: 'group_1',
        recipientId: 'farmer_uid_1',
        recipientRole: 'FARMER',
        amount: 272,
        status: 'TRANSFER_INITIATED',
        referenceNote: 'Admin-approved Razorpay Route transfer (Farmer 100% produce earnings)',
        createdAt: ts,
        updatedAt: ts,
      })
    );
    await assertSucceeds(
      adminDb.collection('products').doc('prod_ponni_1').update({
        status: 'ACTIVE',
        featured: true,
        updatedAt: nowTs(),
      })
    );

    // Admin CANNOT bulk-delete platform orders or OTHER users' account documents
    await assertFails(adminDb.collection('orders').doc('order_1').delete());
    await assertFails(adminDb.collection('users').doc('farmer_uid_2').delete());
    await assertFails(adminDb.collection('users').doc('admin_uid_2').delete());
    // Farmer 2 cannot delete Farmer 1's account
    await assertFails(farmer2Ctx().firestore().collection('users').doc('farmer_uid_1').delete());

    // Self-service "Delete My Account": user can permanently erase ALL their own docs including users/{uid}
    await assertSucceeds(
      customerCtx().firestore().collection('users').doc('customer_uid_1').collection('private').doc('addresses').delete()
    );
    await assertSucceeds(
      customerCtx().firestore().collection('users').doc('customer_uid_1').delete()
    );
    await assertSucceeds(
      farmerCtx().firestore().collection('farmerProfiles').doc('farmer_uid_1').delete()
    );
    await assertSucceeds(
      farmerCtx().firestore().collection('users').doc('farmer_uid_1').delete()
    );
  });
});
