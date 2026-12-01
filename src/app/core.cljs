(ns app.core
  "This namespace contains your application and is the entrypoint for 'yarn start'."
  (:require [reagent.core :as r]
            [app.pages.about :as about]
            [app.pages.contribute :as contribute]
            [app.pages.homepage :as homepage]
            [app.pages.catalogue :as catalogue]
            [app.pages.map-info :as map-info]
            [app.pages.articles.index :as article-index]
            [app.pages.map :refer [historical-map]]
            [app.components.nav :as nav]
            [app.routes :as routes]
            [app.model :as model]
            [app.util.core :refer [rtl-attrs]]
            [app.util.meta :as meta]
            [re-frame.core :as rf]))

(def articles-map
  (->> article-index/entries
       (map (fn [entry]
              [(keyword (str "article-" (:route entry))) [(:component entry)]]))
       (into {})))


(defn- not-found
  "Shown for an address that matches no page."
  []
  (let [arabic? (= :ar @(rf/subscribe [::model/language]))]
    [:div.container (merge {:style {:margin-top "6rem" :margin-bottom "3rem"}}
                           (when arabic? (rtl-attrs)))
     [:div.content
      [:h1.title.is-2 (if arabic? "الصفحة غير موجودة" "Page not found")]
      [:p (if arabic?
            "هذا العنوان لا يطابق أي صفحة في mapBH."
            "This address doesn't match any page on mapBH.")]
      [:div.buttons
       [:a.button.is-light {:href (routes/url-for :home)}
        (if arabic? "الصفحة الرئيسية" "Go to the homepage")]
       [:a.button.is-light {:href (routes/url-for :catalogue)}
        (if arabic? "فهرس الخرائط" "Browse the catalogue")]]]]))

(defn- panels [panel-name route-params nav-id]
  (-> {:home [homepage/homepage]
       :map [historical-map]
       :about [about/about]
       ;; The catalogue reads its search, filter and sort from the URL when it
       ;; mounts. A new key on each navigation remounts it, so Back and Forward
       ;; between two catalogue URLs show what each URL says.
       :catalogue ^{:key nav-id} [catalogue/catalogue]
       :map-info (let [group (get route-params :group)
                       map-id (get route-params :map-id)]
                   [map-info/map-info group map-id])
       :contribute [contribute/contribute]
       :article-index [article-index/article-index]}
      (merge articles-map)
      (get panel-name [not-found])))


(defn ui []
  (let [language (rf/subscribe [::model/language])
        ap       (rf/subscribe [::model/active-panel])
        rp       (rf/subscribe [::model/route-params])
        nav-id   (rf/subscribe [::model/nav-id])]
    (fn []
      ;; Set meta tags for static pages (skip dynamic pages: map-info only)
      (when-not (some #{@ap} [:map-info])
        (when-let [meta-config (meta/get-meta-config-for-route @ap @language)]
          (meta/set-page-meta! meta-config)))
      [:<>
       (if (some #{@ap} [:home]) nil [nav/top])
       [panels @ap @rp @nav-id]
       (if (some #{@ap} [:map :home]) nil [nav/footer])])))


(defn ^:dev/after-load render
  "Render the toplevel component for this app."
  []
  (r/render [ui]
            (.getElementById js/document "app")))


(defn ^:export main
  "Run application startup logic."
  []
  (routes/app-routes)
  (render))
