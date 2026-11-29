package com.ritesh.hoppeconnect;

import android.content.Context;

/**
 * Provides the active AWS CaseRepository backed by CloudConfig.
 */
public final class CaseRepositoryFactory {

    private CaseRepositoryFactory() {}

    public static CaseRepository create(Context context) {
        return new AwsCaseRepository(CloudConfig.getAwsEndpoint(context));
    }
}
