package com.databinder.alert;

import com.databinder.core.entities.Listing;
import com.databinder.core.entities.WatchlistItem;
import com.databinder.core.enums.AlertType;
import com.databinder.core.enums.Language;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Component
public class UnderpricedGapAlert implements IAlert {

    // Dispara se o 1.º mais barato estiver pelo menos 20% abaixo do 2.º no mesmo idioma
    private static final BigDecimal DISCOUNT_THRESHOLD = new BigDecimal("0.80");
    private static final int MIN_SELLER_SALES = 5;

    @Override
    public AlertType getType() {
        return AlertType.UNDERPRICED_GAP;
    }

    @Override
    public boolean shouldTrigger(WatchlistItem item) {
        return findBestGap(item).isPresent();
    }

    @Override
    public String buildHeader(WatchlistItem item) {
        return "Deal Found! Large Price Gap";
    }

    @Override
    public String buildBody(WatchlistItem item) {
        GapResult gap = findBestGap(item)
                .orElseThrow(() -> new IllegalStateException("Gap not found for item " + item.getId()));

        BigDecimal discountPct = BigDecimal.ONE
                .subtract(gap.p1().divide(gap.p2(), 4, RoundingMode.HALF_UP))
                .multiply(new BigDecimal("100"))
                .setScale(1, RoundingMode.HALF_UP);

        return String.format(
                "%s (%s) has a listing at %s€ (incl. shipping), %s%% below the next cheapest (%s€).",
                item.getPrinting().getCard().getName(),
                gap.language(),
                gap.p1().toPlainString(),
                discountPct.toPlainString(),
                gap.p2().toPlainString()
        );
    }

    private Optional<GapResult> findBestGap(WatchlistItem item) {
        Map<Language, List<Listing>> listingsByLanguage = item.getListings();
        if (listingsByLanguage == null || listingsByLanguage.isEmpty()) {
            return Optional.empty();
        }

        GapResult best = null;

        for (Map.Entry<Language, List<Listing>> entry : listingsByLanguage.entrySet()) {
            List<BigDecimal> totalPrices = getSortedTotalPrices(entry.getValue());
            if (totalPrices.size() < 2) {
                continue;
            }

            BigDecimal p1 = totalPrices.get(0);
            BigDecimal p2 = totalPrices.get(1);

            if (p1.compareTo(p2.multiply(DISCOUNT_THRESHOLD)) <= 0) {
                BigDecimal ratio = p1.divide(p2, 4, RoundingMode.HALF_UP);
                if (best == null || ratio.compareTo(best.ratio()) < 0) {
                    best = new GapResult(entry.getKey(), p1, p2, ratio);
                }
            }
        }

        return Optional.ofNullable(best);
    }

    private List<BigDecimal> getSortedTotalPrices(List<Listing> listings) {
        if (listings == null || listings.isEmpty()) {
            return List.of();
        }

        return listings.stream()
                .filter(Objects::nonNull)
                .filter(l -> l.getPrice() != null)
                .filter(l -> l.getSales() == null || l.getSales() >= MIN_SELLER_SALES)
                .map(l -> l.getShipping() != null ? l.getPrice().add(l.getShipping()) : l.getPrice())
                .sorted(Comparator.naturalOrder())
                .toList();
    }

    private record GapResult(Language language, BigDecimal p1, BigDecimal p2, BigDecimal ratio) {}
}