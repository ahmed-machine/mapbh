(ns app.util.url
  "URL parameter utilities for shareable map links"
  (:require [re-frame.core :as rf]
            [app.data :refer [default-map-state]]))

;; Path and query string the router last saw. A page that rewrites its own
;; query records the new value here, so the router can tell a real navigation
;; from a change of #fragment.
(defonce current-token (atom nil))

;; Constants
(def ^:private coordinate-precision 5)
(def ^:private side-by-side-mode "side-by-side")


(defn ^:private decode-form-param
  "Decode parameter that uses form encoding (+ for spaces) and URL encoding"
  [param-value]
  (try
    ;; Handle form encoding: replace + with spaces, then URL decode
    (let [plus-decoded (.replaceAll param-value "+" " ")
          url-decoded (js/decodeURIComponent plus-decoded)]
      url-decoded)
    (catch js/Error _
      param-value)))

(defn get-query-params
  "Parse URL query parameters into a map.
   Handles both form encoding (+ for spaces) and URL encoding.
   Returns empty map if no parameters or on error."
  []
  (try
    (let [search (-> js/window .-location .-search)
          params-str (if (.startsWith search "?")
                       (.substring search 1)
                       search)]
      (if (empty? params-str)
        {}
        (->> (.split params-str "&")
             (map #(.split % "="))
             (filter #(= 2 (count %)))
             (map (fn [[k v]]
                    [(keyword k) (decode-form-param v)]))
             (into {}))))
    (catch js/Error _
      {})))

(defn set-query-params!
  "Replace the query string of `panel`'s page without adding a history entry.
   Does nothing unless that page is the one on screen, so a page that has been
   left cannot rewrite the URL of the page that replaced it."
  [panel params]
  (let [path (.-pathname js/location)]
    (when (re-matches (re-pattern (str "/(en|ar)/" (name panel) "/?")) path)
      (let [search-params (js/URLSearchParams.)]
        (doseq [[k v] params]
          (when (some? v)
            (.set search-params (name k) (str v))))
        (let [query  (.toString search-params)
              search (if (seq query) (str "?" query) "")]
          (when (not= search (.-search js/location))
            ;; Keep history.state: the router stores this entry's key there.
            (.replaceState js/history (.-state js/history) "" (str path search (.-hash js/location)))
            (reset! current-token (str path search))
            (rf/dispatch [:app.events/query-replaced panel search])))))))

(defn parse-coords
  "Parse coordinate string 'lat,lng' to [lat lng]"
  [coord-str]
  (when coord-str
    (try
      (let [[lat lng] (map js/parseFloat (.split coord-str ","))]
        (when (and (not (js/isNaN lat)) (not (js/isNaN lng)))
          [lat lng]))
      (catch js/Error _
        nil))))

(defn ^:private parse-float-with-bounds
  "Parse a string to float with bounds checking"
  [s min-val max-val]
  (when s
    (try
      (let [val (js/parseFloat s)]
        (when (and (not (js/isNaN val)) (>= val min-val) (<= val max-val))
          val))
      (catch js/Error _
        nil))))

(defn parse-zoom
  "Parse zoom level string to number"
  [zoom-str]
  (parse-float-with-bounds zoom-str 0 20))

(defn parse-transparency
  "Parse transparency value string to number between 0 and 1"
  [transparency-str]
  (parse-float-with-bounds transparency-str 0 1))

(defn url-decode-map-id
  "URL decode and validate map ID, handling form encoding"
  [map-id-str]
  (when map-id-str
    (decode-form-param map-id-str)))

(defn url-encode-map-id
  "URL encode map ID for safe inclusion in URL"
  [map-id]
  (when map-id
    (js/encodeURIComponent map-id)))


(defn parse-pinned-base-string
  "Parse a pinned base string 'pinned-GROUP__MAP-ID' into [group map-id]"
  [base-string]
  (when (and base-string (string? base-string) (.startsWith base-string "pinned-"))
    (let [without-prefix (.substring base-string 7)  ; Remove "pinned-" prefix
          delimiter-index (.indexOf without-prefix "__")]
      (when (>= delimiter-index 0)
        (let [group (.substring without-prefix 0 delimiter-index)
              map-id (.substring without-prefix (+ delimiter-index 2))]  ; +2 for __
          [group map-id])))))

(defn find-layer-by-map-id
  "Find layer group and map ID that matches the given map-id string"
  [map-data map-id]
  (when map-id
    (some (fn [[group-name layers]]
            (some (fn [[layer-key _]]
                    (when (= (name layer-key) map-id)
                      [group-name (name layer-key)]))
                  layers))
          map-data)))

(defn should-auto-center?
  "Check if map should auto-center based on URL parameters"
  []
  (let [params (get-query-params)]
    (= "true" (:flyTo params))))

(defn parse-url-params
  "Parse URL parameters into map state, with fallbacks to defaults.
   Position (:lat :lng :zoom) is left out when the URL has no coordinates, so
   the viewer can choose a view that fits its window."
  [map-data]
  (try
    (let [params (get-query-params)]
      (if (empty? params)
        {}
        (let [[lat lng] (parse-coords (:coords params))
              zoom (when (and lat lng)
                     (or (parse-zoom (:zoom params)) (:zoom default-map-state)))
              map-id (:map params)
              selected-layer (or (find-layer-by-map-id map-data map-id)
                                 ;; Links shared while the id was encoded twice
                                 (find-layer-by-map-id map-data (url-decode-map-id map-id))
                                 [(:group default-map-state) (:map-id default-map-state)])
              mode (get params :mode (:mode default-map-state))
              base-raw (get params :base (:base default-map-state))
              base (if (and base-raw (string? base-raw) (.startsWith base-raw "pinned-"))
                     ;; URL decode the base parameter if it's a pinned layer
                     (js/decodeURIComponent base-raw)
                     base-raw)
              ;; Present only when the user chose an opacity on the slider
              user-transparency (parse-transparency (:transparency params))
              transparency (or user-transparency (:transparency default-map-state))
              should-fly (should-auto-center?)]
          (cond-> {}
            selected-layer (assoc :selected selected-layer)
            lat (assoc :lat lat)
            lng (assoc :lng lng)
            zoom (assoc :zoom zoom)
            mode (assoc :mode mode)
            base (assoc :base base)
            transparency (assoc :transparency transparency)
            user-transparency (assoc :user-transparency user-transparency)
            should-fly (assoc :should-auto-center true)))))
    (catch js/Error e
      (.warn js/console "Error parsing URL parameters:" e)
      {})))

(defn truncate-decimal
  "Truncate a number to specified decimal places"
  [n decimal-places]
  (when n
    (let [multiplier (js/Math.pow 10 decimal-places)]
      (/ (js/Math.floor (* n multiplier)) multiplier))))

(defn serialize-map-state
  "Serialize current map state to URL parameters"
  [state]
  (let [{:keys [selected lat lng zoom mode base user-transparency]} state
        [_ map-id] selected
        ;; Truncate lat/lng for cleaner URLs
        truncated-lat (truncate-decimal lat coordinate-precision)
        truncated-lng (truncate-decimal lng coordinate-precision)]
    (cond-> {}
      ;; URLSearchParams encodes the value; encoding it here too wrote %2520.
      map-id (assoc :map map-id)
      (and truncated-lat truncated-lng) (assoc :coords (str truncated-lat "," truncated-lng))
      zoom (assoc :zoom zoom)
      (not= mode (:mode default-map-state)) (assoc :mode mode)
      base (assoc :base base)
      ;; Only an opacity the user chose: otherwise each map opens at its own
      (and user-transparency (not= mode side-by-side-mode)) (assoc :transparency user-transparency))))

(defn update-url-from-map-state!
  "Update browser URL with current map state"
  [state]
  (let [params (serialize-map-state state)]
    (set-query-params! :map params)))
