(ns app.pages.homepage
  (:require [re-frame.core :as rf]
            [app.components.nav :as nav]
            [app.model :as model]
            [app.routes :as routes]
            [app.util.core :refer [arabic-attrs]]))

(defn text
  [arabic?]
  (if arabic?
    {:tagline "رحلة في تاريخ البحرين عبر الخرائط"
     :buttons {:explore "استكشف الخرائط"
               :about "نبذة عن المشروع"
               :articles "مقالات"
               :catalogue "فهرس الخرائط"
               :contribute "ساهم"
               :language "English"}}
    {:tagline "Visualising Bahrain through historic maps."
     :buttons {:explore "Explore Maps"
               :about "About"
               :articles "Articles"
               :catalogue "Catalogue"
               :contribute "Contribute"
               :language "العربية"}}))

(defn homepage
  []
  (let [language* (rf/subscribe [::model/language])]
    (fn []
      (let [language @language*
            arabic? (= language :ar)
            txt (text arabic?)]
        [:div.container.home (when arabic? (arabic-attrs))
         [:div.main-content
          [:div.has-text-centered
           [:h1.logo "mapBH"]
           [:p.home-tagline (:tagline txt)]]
          [:nav.navbar {:role "navigation"}
           [:div.navbar-menu
            [:div.primary-button-container
             [:a.navbar-item.button.is-primary {:href (routes/resume-url-for :map)} (get-in txt [:buttons :explore])]]
            [:div.secondary-buttons-container
             [:a.navbar-item.button {:href (routes/url-for :about)} (get-in txt [:buttons :about])]
             [:a.navbar-item.button {:href (routes/url-for :article-index)} (get-in txt [:buttons :articles])]
             [:a.navbar-item.button {:href (routes/resume-url-for :catalogue)} (get-in txt [:buttons :catalogue])]
             [:a.navbar-item.button {:href (routes/url-for :contribute)} (get-in txt [:buttons :contribute])]]]]]
         [:div.footer-content
          ;; The same labelled links as the footer of the other pages
          [nav/footer-content]
          [:div.has-text-centered.home-language
           [:a.button.is-outlined.is-rounded.language-switch
            {:href @(rf/subscribe [::model/switch-language-url])
             :hrefLang (if arabic? "en" "ar")
             :lang (if arabic? "en" "ar")}
            (get-in txt [:buttons :language])]]]]))))

