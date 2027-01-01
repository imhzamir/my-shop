package com.aaa.myshop.config;

import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("shop")
public record ShopProperties(String name, ZoneId zone, int restockDays, int urgentCoverDays,
                             int deadStockDays, int lowMarginPercent, int lateDueDays, int lateParcelDays, int staffMaxDiscountPercent,
                             String adminUser, String adminPassword, boolean resetPassword) {
}
