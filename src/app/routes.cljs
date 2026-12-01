(ns app.routes
  (:require [bidi.bidi :as bidi]
            [pushy.core :as pushy]
            [re-frame.core :as rf]
            [clojure.string :as str]
            [goog.object :as gobj]
            [app.events :as events]
            [app.model :as model]
            [app.util.url :as url]))

(def url-for (fn [route] (bidi/path-for model/routes route :language @(rf/subscribe [::model/language]))))

(defn resume-url-for
  "Path for `route` plus the query string it last had, so a link back to the
   map or the catalogue returns to where the visitor left it."
  [route]
  (str (url-for route) (get @(rf/subscribe [::model/resume]) route)))

(defn map-info-url
  "Info page for one map."
  [group map-id]
  (str (url-for :map-info)
       "?group=" (js/encodeURIComponent group)
       "&map-id=" (js/encodeURIComponent map-id)))

;; ── History bookkeeping ─────────────────────────────────────────────────
;;
;; Every history entry gets a key in history.state. The router pushes new
;; entries with no state, so on a navigation a missing key means a fresh
;; entry (link click) and an existing key means Back, Forward or a reload.
;; The same key indexes the scroll position the entry was left at.

(def ^:private scroll-storage-key "mapbh-scroll")
(def ^:private max-saved-positions 50)

(defonce ^:private entry-key (atom nil))   ; key of the entry on screen
(defonce ^:private scroll-ys (atom {}))    ; entry key -> scrollY when it was left

(defn- load-scroll-positions []
  (try
    (js->clj (js/JSON.parse (or (.getItem js/sessionStorage scroll-storage-key) "{}")))
    (catch js/Error _ {})))

(defn- save-scroll-positions!
  "Persist positions for the tab, so a reload returns to the same place."
  []
  (when-let [k @entry-key]
    (swap! scroll-ys assoc k (.-scrollY js/window)))
  (try
    (let [recent (into {} (take-last max-saved-positions (sort-by key @scroll-ys)))]
      (.setItem js/sessionStorage scroll-storage-key (js/JSON.stringify (clj->js recent))))
    (catch js/Error _ nil)))

(defn- tag-entry!
  "Give the current history entry a key and return it."
  []
  (let [k (str (.now js/Date) "-" (rand-int 1000000))]
    (.replaceState js/history (js-obj "key" k) "" (.-href js/location))
    k))

(defn- on-navigate
  "Record a move to `panel` and tell the app. Called synchronously by the
   router, so window.scrollY still belongs to the page being left."
  [panel language]
  (let [token (str (.-pathname js/location) (.-search js/location))]
    ;; A change of #fragment alone is not a navigation.
    (when (not= token @url/current-token)
      (let [leaving  @entry-key
            existing (some-> (.-state js/history) (gobj/get "key"))
            k        (or existing (tag-entry!))
            nav-type (cond (nil? leaving) :load
                           existing       :pop
                           :else          :push)]
        (when leaving
          (swap! scroll-ys assoc leaving (.-scrollY js/window)))
        (reset! entry-key k)
        (reset! url/current-token token)
        ;; Synchronous on first load, so the first render is the right page.
        ((if (= nav-type :load) rf/dispatch-sync rf/dispatch)
         [::events/navigated {:panel    panel
                              :language language
                              :query    (url/get-query-params)
                              :search   (.-search js/location)
                              :nav-type nav-type
                              :scroll-y (get @scroll-ys k)}])))))

(defn- dispatch-route [matched-route]
  (on-navigate (:handler matched-route)
               (keyword (get-in matched-route [:route-params :language]))))

(defn- match-route
  "Match a URL token against the app routes. If no match is found and the path
   has a trailing slash, retry without it. This handles nginx's automatic
   trailing-slash redirect when serving pre-rendered article HTML files.

   Returns nil for anything the app does not own. The router also uses this to
   decide which link clicks to intercept, so it must stay partial: a catch-all
   would hijack links to images and documents."
  [token]
  (let [path    (first (str/split token #"\?" 2))
        matched (or (bidi/match-route model/routes path)
                    (when (and (> (count path) 1) (str/ends-with? path "/"))
                      (bidi/match-route model/routes (subs path 0 (dec (count path))))))]
    (when (#{"en" "ar"} (get-in matched [:route-params :language]))
      matched)))

(def history
  (pushy/pushy dispatch-route match-route))

(defn- path-language
  "Language implied by a path the route table did not match."
  [path]
  (cond (str/starts-with? path "/en/") :en
        (str/starts-with? path "/ar/") :ar
        :else (keyword (events/stored-language))))

(defn app-routes []
  (set! (.-scrollRestoration js/history) "manual")
  (reset! scroll-ys (load-scroll-positions))
  (.addEventListener js/window "pagehide" save-scroll-positions!)
  (pushy/start! history)
  ;; The router only dispatches for URLs the route table matches. Anything
  ;; else can only arrive as the first URL of a visit, so handle it once here.
  (when (nil? @entry-key)
    (let [path   (.-pathname js/location)
          search (.-search js/location)]
      (cond
        ;; The bare domain: the language the visitor last used
        (= path "/")
        (pushy/replace-token! history (str "/" (events/stored-language) "/" search))

        ;; A language home page without its trailing slash
        (#{"/en" "/ar"} path)
        (pushy/replace-token! history (str path "/" search))

        :else
        (on-navigate :not-found (path-language path))))))
