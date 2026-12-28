package com.aaa.myshop.pricing;

import com.aaa.myshop.common.*;
import java.math.BigDecimal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class PricingService {
    private static final BigDecimal MAX_PERCENT = BigDecimal.valueOf(1000);
    private final PricingRepository pricing;

    PricingService(PricingRepository pricing) {
        this.pricing = pricing;
    }

    @Transactional(readOnly = true)
    public Pricing get() {
        return pricing.findById(Pricing.ID).orElseThrow();
    }

    /** Changes only the starting values of later purchases, never goods already bought. */
    public void change(BigDecimal fixedCost, BigDecimal profitPercent) {
        get().change(Check.notNegative(fixedCost, "Fixed cost", 2), percent(profitPercent));
    }

    public static BigDecimal percent(BigDecimal value) {
        BigDecimal percent = Check.notNegative(value, "Profit", 2);
        if (percent.compareTo(MAX_PERCENT) > 0) {
            throw new BusinessException("Profit can be at most 1000%.");
        }
        return percent;
    }
}
