package org.Cry_Legende.sHCookieClicker.data;

/** Boutiques. Le nom est la valeur de cookieclicker_shops.SHOP_ID : ne pas le changer. */
public enum ShopKind {
    // Améliorations : se rachètent, ITEMS_PURCHASED = nombre d'achats
    DEFAULT,
    PREMIUM,
    // Designs : un seul achat, ITEMS_PURCHASED = 1
    BLOCK_DESIGN,
    HIT_PARTICLE_DESIGN,
    MENU_DESIGN;

    public static ShopKind parse(String id) {
        for (ShopKind kind : values()) {
            if (kind.name().equals(id)) {
                return kind;
            }
        }
        return null;
    }
}
