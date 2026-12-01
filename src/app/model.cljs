(ns app.model
  (:require [re-frame.core :as rf]
            [bidi.bidi :as bidi]
            [app.pages.articles.index :as article-index]))

(def routes ["/" {[:language "/"] {""           :home
                                   "about"      :about
                                   "map"        :map
                                   "map-info"   :map-info
                                   "catalogue"  :catalogue
                                   "contribute" :contribute
                                   "articles/"  article-index/article-routes}}])

(rf/reg-sub
 ::active-panel
 (fn [db _]
   (or (:active-panel db) :home)))

(rf/reg-sub
 ::language
 (fn [db _]
   (or (:language db) :ar)))

(rf/reg-sub
 ::route-params
 (fn [db _]
   (:route-params db)))

;; Raw query string of the current URL ("?a=b" or ""), kept current as pages
;; rewrite their own query.
(rf/reg-sub
 ::search
 (fn [db _]
   (or (:search db) "")))

;; The page on screen in the other language, keeping the live query string.
;; A subscription rather than a function in app.routes because article pages
;; link to their translation and cannot require app.routes (it requires them).
(rf/reg-sub
 ::switch-language-url
 (fn [db _]
   (let [panel (:active-panel db)
         other (if (= :en (:language db)) :ar :en)]
     (str (or (when (and panel (not= panel :not-found))
                (bidi/path-for routes panel :language other))
              (bidi/path-for routes :home :language other))
          (:search db)))))

;; panel -> the query string it last had, so links back to the map or the
;; catalogue return to where the visitor left it.
(rf/reg-sub
 ::resume
 (fn [db _]
   (:resume db)))

;; Increments on every navigation. Lets a mounted page notice that the URL
;; changed underneath it.
(rf/reg-sub
 ::nav-id
 (fn [db _]
   (:nav-id db 0)))
