(ns app.pages.catalogue
  (:require [reagent.core :as r]
            [re-frame.core :as rf]
            [app.data :as data :refer [maps get-map-text catalogue-thumbnail-name group-label map-text-lang]]
            [app.catalogue-thumbnails :as catalogue-thumbnails]
            [app.routes :as routes]
            [app.util.url :as url]
            [app.util.core :refer [rtl-attrs icon-margin]]
            [app.model :as model]
            [clojure.string :as str]))

(defn text
  [arabic?]
  (if arabic?
    {:page {:title "فهرس الخرائط"
            :subtitle "تصفح وابحث جميع الخرائط"
            :search-placeholder "ابحث في الخرائط..."
            :search-label "ابحث في الخرائط"
            :showing-count (fn [filtered total] (str "عرض " filtered " من " total " خريطة"))
            :no-results (fn [term group]
                          (str "لا توجد خرائط تطابق «" term "»"
                               (when-not (str/blank? group) (str " في مجموعة " group))
                               "."))
            :clear-search "مسح البحث"
            :show-group (fn [group] (str "عرض خرائط مجموعة " group))
            :remove-group (fn [group] (str "إزالة تصفية المجموعة " group))}
     :buttons {:info "تفاصيل"
               :view "عرض"}
     :table {:title "العنوان"
             :year "السنة"
             :group "المجموعة"
             :scale "المقياس"
             :source "المصدر"
             :issuer "الناشر"
             :links "روابط"}}
    {:page {:title "Catalogue"
            :subtitle "Browse and search through maps"
            :search-placeholder "Search maps..."
            :search-label "Search maps"
            :showing-count (fn [filtered total] (str "Showing " filtered " of " total " maps"))
            :no-results (fn [term group]
                          (str "No maps match “" term "”"
                               (when-not (str/blank? group) (str " in " group))
                               "."))
            :clear-search "Clear search"
            :show-group (fn [group] (str "Show maps in " group))
            :remove-group (fn [group] (str "Remove the " group " filter"))}
     :buttons {:info "Info"
               :view "View"}
     :table {:title "Title"
             :year "Year"
             :group "Group"
             :scale "Scale"
             :source "Source"
             :issuer "Issuer"
             :links "Links"}}))

(defn- generate-json-ld*
  "Generate JSON-LD structured data for the map catalogue dataset. Primarily used for SEO indexing."
  [language all-data]
  (let [arabic? (= language :ar)
        ;; Calculate temporal coverage from years
        years (remove nil? (map :year all-data))
        min-year (when (seq years) (apply min years))
        max-year (when (seq years) (apply max years))
        ;; Create the main dataset structure
        dataset (merge
                 {"@context" "https://schema.org/"
                  "@type" "Dataset"
                  "name" (if arabic?
                           "ارشيف  خرائط البحرين الرقمي - mapBH"
                           "mapBH - Digital Map Archive")
                  "description" (if arabic?
                                  "أرشيف رقمي شامل للخرائط التاريخية للبحرين من القرن الثاني عشر حتى اليوم، يوفر أدوات تفاعلية للمقارنة والبحث في التطور العمراني والجغرافي للمملكة"
                                  "A comprehensive digital archive of historical maps of Bahrain from the 12th century to today, providing interactive tools for comparing and researching the urban and geographic evolution of Bahrain")
                  "keywords" (if arabic?
                               ["خرائط البحرين" "خرائط تاريخية" "الخليج العربي" "التراث العمراني" "أرشيف رقمي" "المنامة" "المحرق"]
                               ["Bahrain maps" "historical cartography" "Persian Gulf" "Arabian Gulf" "urban heritage" "digital archive" "Manama" "Muharraq"])
                  "creator" {"@type" "Organization"
                            "name" "mapBH"
                            "url" "https://www.mapbh.org"}
                  "license" "https://creativecommons.org/licenses/by-nc/4.0/"
                  "spatialCoverage" {"@type" "Place"
                                    "name" (if arabic? "البحرين" "Bahrain")
                                    "geo" {"@type" "GeoCoordinates"
                                          "latitude" 26.066700
                                          "longitude" 50.557700}}
                  "url" "https://www.mapbh.org/catalogue"
                  "includedInDataCatalog" {"@type" "DataCatalog"
                                          "name" "mapBH Digital Archive"}
                  "distribution" {"@type" "DataDownload"
                                 "encodingFormat" "application/geo+json"
                                 "contentUrl" "https://map.mapbh.org"}}
                 ;; Add temporal coverage if we have years
                 (when (and min-year max-year)
                   {"temporalCoverage" (if (= min-year max-year)
                                         (str min-year)
                                         (str min-year "/" max-year))})
                 ;; Add individual maps as hasPart subdatasets
                 {"hasPart" (->> all-data
                                (filter :title)
                                (map (fn [map-item]
                                       (merge
                                        {"@type" "Dataset"
                                         "name" (:title map-item)}
                                        (when (:description map-item)
                                          {"description" (:description map-item)})
                                        (when (:year map-item)
                                          {"temporalCoverage" (str (:year map-item))})
                                        (when (:source map-item)
                                          {"creator" {"@type" "Organization"
                                                     "name" (:source map-item)}})
                                        (when (:scale map-item)
                                          {"additionalProperty" {"@type" "PropertyValue"
                                                                "name" "Scale"
                                                                "value" (:scale map-item)}})
                                        (when (:issuer map-item)
                                          {"publisher" {"@type" "Organization"
                                                       "name" (:issuer map-item)}}))))
                                vec)})]
    ;; Return as JSON string for script tag
    (js/JSON.stringify (clj->js dataset) nil 2)))

;; The map data never changes while the page is open, so this is built once
;; per language rather than on every keystroke in the search box.
(def generate-json-ld (memoize generate-json-ld*))

(defn safe-parse-int
  "Safely parse integer with radix, returning nil if invalid"
  [s]
  (when s
    (let [parsed (js/parseInt s 10)]
      (when-not (js/isNaN parsed) parsed))))

(defn- flatten-map-data*
  "Convert map data structure to flat list for table display"
  [language]
  (for [[map-id map-info] maps]
    (let [groups (:groups map-info)
          title (get-map-text map-info language :title)
          description (get-map-text map-info language :description)
          notes (get-map-text map-info language :notes)]
      {:map-id map-id
       :title title
       ;; "en" when an Arabic page shows the English title
       :title-lang (map-text-lang map-info language :title)
       :description description
       :notes notes
       :year (:year map-info)
       :scale (:scale map-info)
       :source (:source map-info)
       :issuer (:issuer map-info)
       :viewable (:viewable map-info)
       :group (if (> (count groups) 1)
               (str/join ", " groups)
               (first groups))
       ;; The groups' names in the page language, for display and search
       :group-label (str/join ", " (map #(group-label % language) groups))
       :all-groups (vec groups)
       :thumbnail (let [name (catalogue-thumbnail-name map-info)]
                    (when (contains? catalogue-thumbnails/available name)
                      (js/encodeURI (str "/img/catalogue/" name ".webp"))))
       :has-description (not (str/blank? description))
       :has-notes (not (str/blank? notes))
       :has-english true
       :has-arabic (not (str/blank? (get-map-text map-info :ar :title)))})))

;; Built once per language; a vector, so the memoised value is fully realised.
(def flatten-map-data (memoize (comp vec flatten-map-data*)))

(defn clean-and-parse-number
  "Clean comma-separated number and parse safely"
  [number-str]
  (-> number-str (str/replace #"," "") safe-parse-int))

(defn parse-scale-ratio
  "Parse scale ratio string to numerical value for sorting (e.g., '1:25,000' -> 25000)"
  [scale-str]
  (when scale-str
    (try
      (let [scale-str (str scale-str)
            ;; Match patterns like "1:25,000", "1:25000", "1/25000", etc.
            ratio-match (re-find #"1[:\/]\s*([0-9,]+)" scale-str)]
        (or
         (when ratio-match
           (clean-and-parse-number (second ratio-match)))
         (when-let [number-match (re-find #"([0-9,]+)" scale-str)]
           (clean-and-parse-number (first number-match)))
         999999)) ;; Default large number for non-parseable scales
      (catch js/Error _ 999999))))

(defn sort-data
  "Sort data by given key and direction"
  [data sort-key sort-dir]
  (let [sorted (case sort-key
                 :year (sort-by #(or (:year %) 0) data)
                 :title (sort-by #(str/lower-case (or (:title %) "")) data)
                 :group (sort-by #(str/lower-case (or (:group-label %) "")) data)
                 :scale (sort-by #(parse-scale-ratio (:scale %)) data)
                 :source (sort-by #(str/lower-case (or (:source %) "")) data)
                 :issuer (sort-by #(str/lower-case (or (:issuer %) "")) data)
                 data)]
    (if (= sort-dir :desc)
      (reverse sorted)
      sorted)))

(def ^:private sort-keys [:title :year :group :scale :source :issuer])

;; Below this width the catalogue is a list of rows instead of a table
(def ^:private phone-query "(max-width: 768px)")

(defn- primary-group [item]
  (if (:all-groups item)
    (first (:all-groups item))
    (:group item)))

(defn- set-sort!
  "Sort by `key`: a new key starts ascending, the current key flips direction."
  [sort-state key]
  (swap! sort-state
         (fn [state]
           (if (= (:sort-key state) key)
             (assoc state :sort-dir (if (= (:sort-dir state) :asc) :desc :asc))
             (assoc state :sort-key key :sort-dir :asc)))))

(defn- thumbnail
  "A small picture of the map beside its title; a blank square when it has
   none, so titles stay lined up. The title next to it names the map, so the
   picture has no text of its own."
  [item]
  (if-let [src (:thumbnail item)]
    [:img.catalogue-thumb {:src src
                           :alt ""
                           :width 128
                           :height 128
                           :loading "lazy"
                           :decoding "async"}]
    [:span.catalogue-thumb.is-empty]))

(defn- group-button
  "A group name that filters the catalogue to that group."
  [group language txt selected-group-filter update-url-fn]
  (let [label (group-label group language)]
    [:button.tag.tag-group
     {:type "button"
      :aria-label ((get-in txt [:page :show-group]) label)
      :on-click #(do (reset! selected-group-filter group)
                     (update-url-fn))}
     label]))

(defn catalogue-table
  "Tablets and desktops: the catalogue as a table, sorted by its headers."
  [sorted-data sort-state language selected-group-filter update-url-fn]
  (let [{:keys [sort-key sort-dir]} @sort-state
        arabic? (= language :ar)
        txt (text arabic?)
        header (fn [key]
                 [:th {:aria-sort (if (= sort-key key)
                                    (if (= sort-dir :asc) "ascending" "descending")
                                    "none")}
                  [:button.sort-header
                   {:type "button"
                    :on-click #(do (set-sort! sort-state key)
                                   (update-url-fn))}
                   (get-in txt [:table key])
                   [:span.sort-icon {:aria-hidden true}
                    (when (= sort-key key)
                      (if (= sort-dir :asc) "↑" "↓"))]]])]

    [:div.table-container
     [:table.table.is-striped.is-hoverable.is-fullwidth.is-narrow-mobile
      [:thead
       [:tr
        ;; Links to each map's page and to the map viewer
        [:th.catalogue-actions-col [:span.is-sr-only (get-in txt [:table :links])]]
        (for [key sort-keys]
          ^{:key key} [header key])]]
      [:tbody
       (doall
        (for [item sorted-data]
          [:tr {:key (:map-id item)}
           ;; Actions column moved to first position
           [:td
            (let [is-viewable (not= false (:viewable item))]
              [:div.buttons.are-small.catalogue-actions
               [:a.button.is-light.is-small
                {:href (routes/map-info-url (primary-group item) (:map-id item))}
                [:i.fas.fa-info-circle {:style (icon-margin language)}]
                (get-in txt [:buttons :info])]
               (when is-viewable
                 [:a.button.is-light.is-small
                  {:href (str (routes/url-for :map)
                              "?map=" (js/encodeURIComponent (:map-id item))
                              "&flyTo=true")}
                  [:i.fas.fa-map {:style (icon-margin language)}]
                  (get-in txt [:buttons :view])])])]
           [:td
            [:div.catalogue-title-cell
             [thumbnail item]
             [:strong {:lang (:title-lang item) :dir "auto"} (:title item)]]]
           [:td (when (:year item) (:year item))]
           [:td
            [:div.field.is-grouped.is-grouped-multiline
             (for [group (or (:all-groups item) [(:group item)])]
               [:div.control {:key group}
                [group-button group language txt selected-group-filter update-url-fn]])]]
           [:td {:dir "ltr"} (:scale item)]
           ;; Sources and issuers are in English
           [:td {:lang "en" :dir "auto"} (:source item)]
           [:td {:lang "en" :dir "auto"} (:issuer item)]]))]]]))

(defn catalogue-list
  "Phones: one two-line row per map (title; year, group and scale). The whole
   row opens the map's page."
  [sorted-data]
  [:ul.catalogue-list
   (for [item sorted-data]
     ^{:key (:map-id item)}
     [:li
      [:a.catalogue-row {:href (routes/map-info-url (primary-group item) (:map-id item))}
       [thumbnail item]
       ;; dir "auto": a title shown in English on an Arabic page is cut at its
       ;; end, not its beginning
       [:span.catalogue-row-text
        [:span.catalogue-row-title {:lang (:title-lang item) :dir "auto"} (:title item)]
        [:span.catalogue-row-meta {:dir "auto"}
         (str/join " · " (remove str/blank? [(some-> (:year item) str) (:group-label item) (:scale item)]))]]
       ;; Mirrors itself in right-to-left text
       [:span.catalogue-row-chevron {:aria-hidden true} "›"]]])])

(defn search-filter
  "Filter data based on search term, matching all words"
  [search-term data]
  (if (str/blank? search-term)
    data
    (let [search-words (->> (str/split (str/lower-case search-term) #"\s+")
                            (remove str/blank?))]
      (filter (fn [item]
                (let [searchable-text (str/lower-case
                                       (str/join " "
                                                 (filter identity
                                                         [(:title item) (:group item) (:group-label item) (:source item) (:issuer item)
                                                          (:scale item) (:description item) (:notes item) (str (:year item))])))]
                  (every? #(str/includes? searchable-text %) search-words)))
              data))))

(defn group-filter
  "Filter data based on selected group"
  [selected-group data]
  (if (str/blank? selected-group)
    data
    (filter (fn [item]
              (if (:all-groups item)
                (some #(= % selected-group) (:all-groups item))
                (= (:group item) selected-group)))
            data)))

(defn parse-catalogue-params
  "Parse URL parameters for catalogue page"
  []
  (let [params (url/get-query-params)]
    {:search (or (:search params) "")
     :group (or (:group params) "")
     :sort (keyword (or (:sort params) "year"))
     :dir (keyword (or (:dir params) "asc"))
     }))

(defn update-catalogue-url!
  "Update URL with current catalogue filters without page reload"
  [search group sort-key sort-dir]
  (let [params (cond-> {}
                 (not (str/blank? search)) (assoc :search search)
                 (not (str/blank? group)) (assoc :group group)
                 (and sort-key (not= sort-key :year)) (assoc :sort (name sort-key))
                 (and sort-dir (not= sort-dir :asc)) (assoc :dir (name sort-dir)))]
    (url/set-query-params! :catalogue params)))

(def ^:private search-url-delay-ms
  "Pause in typing before the search is written to the URL."
  300)

(defn catalogue
  []
  (let [language* (rf/subscribe [::model/language])
        initial-params (parse-catalogue-params)
        search-term (r/atom (:search initial-params))
        selected-group-filter (r/atom (:group initial-params))
        sort-state (r/atom {:sort-key (:sort initial-params)
                           :sort-dir (:dir initial-params)})
        url-timer (atom nil)
        update-url-fn (fn []
                        (some-> @url-timer js/clearTimeout)
                        (reset! url-timer nil)
                        (update-catalogue-url!
                         @search-term
                         @selected-group-filter
                         (:sort-key @sort-state)
                         (:sort-dir @sort-state)))
        ;; Typing writes the URL once the visitor pauses, not on every key.
        ;; Leaving the box writes it at once, so a link clicked straight
        ;; after typing still leaves the search in this page's history entry.
        update-url-soon-fn (fn []
                             (some-> @url-timer js/clearTimeout)
                             (reset! url-timer (js/setTimeout update-url-fn search-url-delay-ms)))
        flush-url-fn (fn []
                       (when @url-timer (update-url-fn)))
        phone-mql (.matchMedia js/window phone-query)
        phone? (r/atom (.-matches phone-mql))
        on-phone-change (fn [e] (reset! phone? (.-matches e)))]
    (r/create-class
     {;; A write still pending when the page is left would land on whichever
      ;; catalogue entry comes next (Back from one search to another).
      :component-will-unmount (fn []
                                (some-> @url-timer js/clearTimeout)
                                (reset! url-timer nil)
                                (.removeEventListener phone-mql "change" on-phone-change))
      :component-did-mount (fn []
                             (.addEventListener phone-mql "change" on-phone-change))
      :reagent-render
      (fn []
      (let [language @language*
            arabic? (= language :ar)
            txt (text arabic?)
            all-data (flatten-map-data language)
            group-filtered-data (group-filter @selected-group-filter all-data)
            filtered-data (search-filter @search-term group-filtered-data)
            sorted-data (sort-data filtered-data (:sort-key @sort-state) (:sort-dir @sort-state))
            json-ld (generate-json-ld language all-data)]
        [:div.container.page (when arabic? (rtl-attrs))
         ;; JSON-LD structured data script tag (SEO)
         [:script {:type "application/ld+json"
                   :dangerouslySetInnerHTML {:__html json-ld}}]
         [:div.content
          [:h1.title.page-title (get-in txt [:page :title])]
          [:p.page-subtitle (get-in txt [:page :subtitle])]

          ;; Mobile-first search field
          [:div.field.catalogue-search
           [:div.control (if arabic? {:class "has-icons-right"} {:class "has-icons-left"})
            [:input.input
             {:type "search"
              :aria-label (get-in txt [:page :search-label])
              :placeholder (get-in txt [:page :search-placeholder])
              :value @search-term
              :on-change #(do
                           (reset! search-term (-> % .-target .-value))
                           (update-url-soon-fn))
              :on-blur flush-url-fn}]
            [:span.icon (if arabic? {:class "is-right"} {:class "is-left"})
             [:i.fas.fa-search]]]]]

          ;; Active group filter, with a button to remove it
          (when (not (str/blank? @selected-group-filter))
            [:div.field
             [:div.control
              [:button.button.is-small.is-brand-light.catalogue-group-filter
               {:type "button"
                :aria-label ((get-in txt [:page :remove-group]) (group-label @selected-group-filter language))
                :on-click #(do
                            (reset! selected-group-filter "")
                            (update-url-fn))}
               [:span (group-label @selected-group-filter language)]
               [:i.fas.fa-times {:aria-hidden true}]]]])

          ;; Sorting is done with the table's column headers
          [:div.catalogue-toolbar
           [:p.catalogue-count {:aria-live "polite"}
            ((get-in txt [:page :showing-count]) (count filtered-data) (count all-data))]]

          (cond
            (empty? sorted-data)
            [:div.catalogue-empty
             [:p ((get-in txt [:page :no-results]) @search-term (group-label @selected-group-filter language))]
             [:button.button.is-light
              {:type "button"
               :on-click #(do (reset! search-term "")
                              (update-url-fn))}
              (get-in txt [:page :clear-search])]]

            @phone?
            [catalogue-list sorted-data]

            :else
            [catalogue-table sorted-data sort-state language selected-group-filter update-url-fn])]))})))
