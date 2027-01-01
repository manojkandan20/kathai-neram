package com.manojkandan.kathaineram;

import android.app.Activity;
import android.content.SharedPreferences;
import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;
import java.util.Collections;
import java.util.List;
import org.json.JSONException;
import org.json.JSONObject;

/** One purchase, "full_pack", bought once through Google Play. The APK the owner shares himself uses Direct instead. */
class Store {
    interface Listener { void changed(String json); }
    static final String PACK = "full_pack";
    private final Activity activity;
    private final Listener listener;
    private final SharedPreferences prefs;
    private BillingClient client;
    private volatile ProductDetails pack;
    private volatile String price = "";

    Store(Activity activity, Listener listener) {
        this.activity = activity;
        this.listener = listener;
        prefs = activity.getSharedPreferences("store", Activity.MODE_PRIVATE);
        if (Direct.ON) return;
        client = BillingClient.newBuilder(activity)
                .setListener((result, purchases) -> {
                    if (result.getResponseCode() == BillingClient.BillingResponseCode.OK && purchases != null) handle(purchases, false);
                    else if (result.getResponseCode() == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) refresh(false);
                })
                .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                .enableAutoServiceReconnection()
                .build();
        client.startConnection(new BillingClientStateListener() {
            @Override public void onBillingSetupFinished(BillingResult result) {
                if (result.getResponseCode() == BillingClient.BillingResponseCode.OK) { loadPrice(); refresh(false); }
            }
            @Override public void onBillingServiceDisconnected() { }
        });
    }

    String state(String message) {
        try {
            JSONObject o = new JSONObject().put("mode", Direct.ON ? "direct" : "play")
                    .put("owned", Direct.ON ? Direct.owned(activity) : prefs.getBoolean("owned", false)).put("price", Direct.ON ? Direct.price() : price);
            if (message != null) o.put("msg", message);
            return o.toString();
        } catch (JSONException e) { return "{}"; }
    }

    private void own(boolean owned) { prefs.edit().putBoolean("owned", owned).apply(); }

    private void loadPrice() {
        QueryProductDetailsParams q = QueryProductDetailsParams.newBuilder().setProductList(Collections.singletonList(
                QueryProductDetailsParams.Product.newBuilder().setProductId(PACK).setProductType(BillingClient.ProductType.INAPP).build())).build();
        client.queryProductDetailsAsync(q, (result, found) -> {
            if (result.getResponseCode() != BillingClient.BillingResponseCode.OK || found.getProductDetailsList().isEmpty()) return;
            pack = found.getProductDetailsList().get(0);
            ProductDetails.OneTimePurchaseOfferDetails offer = pack.getOneTimePurchaseOfferDetails();
            if (offer != null) price = offer.getFormattedPrice();
            listener.changed(state(null));
        });
    }

    /** Asks Google Play what this account owns, so a new phone or a refund is handled. */
    void refresh(boolean tell) {
        if (client == null) return;
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(), (result, purchases) -> {
            if (result.getResponseCode() == BillingClient.BillingResponseCode.OK) handle(purchases, true);
            else if (tell) { listener.changed(state("wait")); return; }
            if (tell && !prefs.getBoolean("owned", false)) listener.changed(state("none2"));
        });
        if (pack == null) loadPrice();
    }

    private void handle(List<Purchase> purchases, boolean complete) {
        boolean owned = false, pending = false;
        for (Purchase p : purchases) {
            if (!p.getProducts().contains(PACK)) continue;
            if (p.getPurchaseState() == Purchase.PurchaseState.PENDING) pending = true;
            if (p.getPurchaseState() != Purchase.PurchaseState.PURCHASED) continue;
            owned = true;
            // Google refunds a purchase that is not acknowledged within three days.
            if (!p.isAcknowledged()) client.acknowledgePurchase(
                    AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.getPurchaseToken()).build(), r -> { });
        }
        if (owned || complete) own(owned);
        listener.changed(state(pending && !owned ? "pend" : null));
    }

    void buy() {
        ProductDetails p = pack;
        if (client == null || p == null) { listener.changed(state("wait")); return; }
        BillingFlowParams.ProductDetailsParams.Builder item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(p);
        ProductDetails.OneTimePurchaseOfferDetails offer = p.getOneTimePurchaseOfferDetails();
        if (offer != null && offer.getOfferToken() != null) item.setOfferToken(offer.getOfferToken());
        client.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(Collections.singletonList(item.build())).build());
    }

    void close() { if (client != null) client.endConnection(); }
}
