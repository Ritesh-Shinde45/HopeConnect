package com.ritesh.hoppeconnect;

import android.content.Context;

/**
 * Selects between AppwriteCaseRepository and AwsCaseRepository based on CloudConfig.
 */
public final class CaseRepositoryFactory {

    private CaseRepositoryFactory() {}

    public static CaseRepository create(Context context) {
        if (CloudConfig.isAwsEnabled(context)) {
            return new AwsCaseRepository(CloudConfig.getAwsEndpoint(context));
        }
        return new AppwriteCaseRepository();
    }
}
