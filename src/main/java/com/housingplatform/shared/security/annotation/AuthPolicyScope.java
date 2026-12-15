package com.housingplatform.shared.security.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface AuthPolicyScope {

    Policy value();

    enum Policy {
        /** No authentication required */
        UNSECURED,

        /** Requires authentication with any valid scope */
        AUTHENTICATED,

        /** Requires buyer scope */
        BUYER_SECURED,

        /** Requires banker scope */
        BANKER_SECURED,

        /** Requires realtor scope */
        REALTOR_SECURED,

        /** Requires supplier scope */
        SUPPLIER_SECURED,

        /** Requires admin scope */
        ADMIN_SECURED,

        /**
         * Requires super-admin scope. Not satisfied by a plain admin token — the {@code admin}
         * scope bypass in {@link com.housingplatform.shared.security.ScopeAuthorizationFilter} is
         * disabled for endpoints carrying this policy.
         */
        SUPER_ADMIN_SECURED,

        /**
         * The books: a finance admin or a super admin. Like super admin, not opened by the blanket
         * {@code admin} scope: a platform admin who is neither does not read the ledger.
         */
        FINANCE_SECURED
    }
}
