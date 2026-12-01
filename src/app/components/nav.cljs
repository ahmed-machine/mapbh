(ns app.components.nav
  (:require [app.routes :as routes]
            [app.model :as model]
            [app.util.core :refer [rtl-attrs]]
            [reagent.core :as r]
            [re-frame.core :as rf]))

(def nav-items-en
  [{:key :about :label "About" :route :about}
   {:key :article-index :label "Articles" :route :article-index}
   {:key :catalogue :label "Catalogue" :route :catalogue}
   {:key :contribute :label "Contribute" :route :contribute :class "contribute-button"}
   {:key :map :label "Map" :route :map}])

(def nav-items-ar
  [{:key :map :label "الخارطة" :route :map}
   {:key :about :label "نبذة" :route :about}
   {:key :article-index :label "مقالات" :route :article-index}
   {:key :catalogue :label "فهرس" :route :catalogue}
   {:key :contribute :label "ساهم" :route :contribute :class "contribute-button"}])

(defn render-nav-item
  [active-panel {:keys [key label route class]}]
  (let [base-classes "navbar-item"
        classes (cond-> base-classes
                  class (str " " class)
                  (= active-panel key) (str " is-active"))]
    ;; The map and the catalogue reopen where the visitor left them.
    [:a {:href (routes/resume-url-for route)
         :class classes}
     label]))

(defn language-switcher
  "A real link to this page in the other language, so the router records one
   history entry and the keyboard can reach it. The link is a 44 px target;
   the pill inside it is what shows."
  [is-arabic]
  [:a.language-toggle
   {:href @(rf/subscribe [::model/switch-language-url])
    :hrefLang (if is-arabic "en" "ar")
    :aria-label (if is-arabic "English" "العربية")}
   [:span.language-toggle-pill
    [:span.lang-code {:class (when-not is-arabic "is-current")} "en"]
    [:span.lang-separator "/"]
    [:span.lang-code.arabic-text {:class (when is-arabic "is-current")} "ع"]]])

(defn top
  "Top navigation bar - Form-2 component with internal language subscription.
   On phones the items fold into a menu opened by a button; it closes when
   one of its links is followed or on any other navigation."
  []
  (let [language* (rf/subscribe [::model/language])
        active-panel* (rf/subscribe [::model/active-panel])
        nav-id* (rf/subscribe [::model/nav-id])
        ;; The navigation that was on screen when the phone menu was opened.
        ;; The menu shows only while that is still the case.
        opened-at (r/atom nil)]
    (fn []
      (let [language @language*
            active-panel @active-panel*
            is-arabic (= language :ar)
            nav-items (if is-arabic nav-items-ar nav-items-en)
            nav-class (if is-arabic "navbar-end" "navbar-start is-vcentered")
            open? (= @opened-at @nav-id*)]
        [:nav.navbar.is-fixed-top (merge {:aria-label (if is-arabic "القائمة الرئيسية" "Main")
                                          :class (when open? "has-open-menu")
                                          :on-key-down (fn [e]
                                                         (when (and open? (= "Escape" (.-key e)))
                                                           (reset! opened-at nil)))}
                                         (when is-arabic (rtl-attrs)))
         [:div.navbar-brand
          [:a.nav-logo.is-vcentered {:href (routes/url-for :home)}
           [:p.column.logo "mapBH"]]
          ;; Phones: the language link and the menu button stay in the bar
          [:div.navbar-brand-end.is-hidden-tablet
           [language-switcher is-arabic]
           [:button.navbar-burger
            {:type "button"
             :class (when open? "is-active")
             :aria-label (if is-arabic "القائمة" "Menu")
             :aria-expanded open?
             :aria-controls "site-menu"
             :on-click #(reset! opened-at (when-not open? @nav-id*))}
            [:span {:aria-hidden true}]
            [:span {:aria-hidden true}]
            [:span {:aria-hidden true}]]]]
         [:div#site-menu.navbar-menu.is-active
          {:class (when open? "is-open")
           ;; Following any link closes the menu, even one to the page on
           ;; screen (which is not a navigation)
           :on-click (fn [e]
                       (when (.closest (.-target e) "a")
                         (reset! opened-at nil)))}
          ;; Main nav items
          [:div {:class nav-class}
           (for [item nav-items]
             ^{:key (:key item)} [render-nav-item active-panel item])]
          ;; Language switcher in opposite corner (phones have it in the bar)
          [:div {:class (str (if is-arabic "navbar-start" "navbar-end") " is-hidden-mobile")}
           [language-switcher is-arabic]]]]))))

(def social-links
  [{:href "https://twitter.com/map_bh" :icon "fab fa-twitter" :en "Twitter" :ar "تويتر"}
   {:href "https://github.com/ahmed-machine/mapbh" :icon "fab fa-github" :en "GitHub" :ar "جيت هب"}
   {:href "mailto:mapbh.org@gmail.com" :icon "fas fa-envelope" :en "Email" :ar "بريد إلكتروني"}
   {:href "https://instagram.com/map_bh" :icon "fab fa-instagram" :en "Instagram" :ar "إنستغرام"}
   {:href "https://buymeacoffee.com/mapbh" :icon "fas fa-heart" :en "Buy Me a Coffee" :ar "ادعمنا"}])

(defn footer-content []
  (let [language @(rf/subscribe [::model/language])]
    [:div.content.has-text-centered
     (for [link social-links]
       ^{:key (:href link)}
       [:a.social-link {:href (:href link)
                        :aria-label (get link language)}
        [:i {:class (:icon link)}]])]))

(defn footer
  "Footer navigation - Form-2 component with internal language subscription"
  []
  (let [language* (rf/subscribe [::model/language])]
    (fn []
      (let [is-arabic (= @language* :ar)]
        [:footer.footer (when is-arabic (rtl-attrs))
         [footer-content]]))))
