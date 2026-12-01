(ns app.events
  (:require [re-frame.core :as re-frame]
            [reagent.core :as reagent]))

(def ^:private language-storage-key "mapbh-lang")

(defn stored-language
  "Language the visitor last used, as \"en\" or \"ar\". Arabic when unknown."
  []
  (let [stored (try (.getItem js/localStorage language-storage-key)
                    (catch js/Error _ nil))]
    (if (#{"en" "ar"} stored) stored "ar")))

;; The single event for every route change: first load, link click, Back and
;; Forward. The router has already updated the URL by the time this runs, so
;; the handler only mirrors it into the db.
;;
;;   :nav-type  :load | :push | :pop
;;   :query     parsed query string, as of this navigation
;;   :search    raw query string ("?a=b" or ""), used to build links
;;   :scroll-y  position saved for this history entry, when there is one
(re-frame/reg-event-fx
 ::navigated
 (fn [{:keys [db]} [_ {:keys [panel language query search nav-type scroll-y]}]]
   (let [language-switch? (and (= nav-type :push)
                               (= panel (:active-panel db))
                               (not= language (:language db)))]
     (cond-> {:db (-> db
                      (assoc :active-panel panel
                             :language language
                             :route-params (assoc query :language (name language))
                             :search search
                             :nav-id (inc (:nav-id db 0)))
                      (assoc-in [:resume panel] search))
              :remember-language language}
       ;; Switching language keeps the reader where they were on the page.
       (not language-switch?)
       (assoc :scroll-to (if (= nav-type :push) 0 (or scroll-y 0)))))))

;; A page rewrote its own query string (map moved, catalogue filtered).
(re-frame/reg-event-db
 ::query-replaced
 (fn [db [_ panel search]]
   (-> db
       (assoc :search search)
       (assoc-in [:resume panel] search))))

(re-frame/reg-fx
 :remember-language
 (fn [language]
   (try (.setItem js/localStorage language-storage-key (name language))
        (catch js/Error _ nil))
   ;; The page's language, for screen readers, search engines and fonts. Text
   ;; in the other language is marked where it appears.
   (set! (.-lang js/document.documentElement) (name language))
   (when-let [skip-link (.querySelector js/document "a.sr-only-focusable")]
     (set! (.-textContent skip-link)
           (if (= language :ar) "انتقل إلى المحتوى الرئيسي" "Skip to main content")))))

(defn- scroll-when-reachable!
  "Scroll to y once the page is tall enough to reach it. Pages whose images
   carry no dimensions keep growing after first render, so retry for a while."
  [y attempts]
  (let [max-y (- (.-scrollHeight js/document.documentElement) (.-innerHeight js/window))]
    (if (or (<= y max-y) (zero? attempts))
      (.scrollTo js/window 0 y)
      (js/requestAnimationFrame #(scroll-when-reachable! y (dec attempts))))))

(re-frame/reg-fx
 :scroll-to
 (fn [y]
   (reagent/after-render #(scroll-when-reachable! y 60))))
