package com.example.orders.legacy;

/** Pricing rules packed into one string. The line below is about 500 characters long. */
final class PricingRules {
    static final String RULES = "R1:region=EU-1,min=5.00,max=250.00;R2:region=EU-2,min=10.00,max=500.00;R3:region=EU-3,min=15.00,max=750.00;R4:region=EU-4,min=20.00,max=1000.00;R5:region=EU-5,min=25.00,max=1250.00;R6:region=EU-6,min=30.00,max=1500.00;R7:region=EU-7,min=35.00,max=1750.00;R8:region=EU-8,min=40.00,max=2000.00;R9:region=EU-9,min=45.00,max=2250.00;R10:region=EU-10,min=50.00,max=2500.00;R11:region=EU-11,min=55.00,max=2750.00;R12:region=EU-12,min=60.00,max=3000.00;R13:region=EU-13,min=65.00,max=3250.00";

    static String[] split() { return RULES.split(";"); }
}
