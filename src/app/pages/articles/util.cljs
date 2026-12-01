(ns app.pages.articles.util
  (:require [clojure.string :as str]
            [app.image-sizes :as image-sizes]
            [app.util.core :refer [srcset-url]]))

;; How wide page images are drawn: at most 960 CSS px, or the page width less
;; its margins on narrower screens. The browser uses this to pick a copy.
(def ^:private page-image-sizes "(max-width: 1008px) calc(100vw - 3rem), 960px")

(defn img-attrs
  "Attributes for an <img> of a page image under /img: the resized WebP copies
   made by scripts/make-webp.sh, the image's size so the page does not jump as
   it loads, and lazy loading. `overrides` is merged last.

   An image with no copies yet (not listed in app.image-sizes) is shown as it
   is; run the script to make them."
  ([src] (img-attrs src nil))
  ([src overrides]
   (merge
    (if-let [[width height] (get image-sizes/sizes src)]
      ;; The copies the script makes: 800 px, plus 1200 and 1600 px when the
      ;; original is wider than the copy below them
      (let [url    (srcset-url src)
            copies (for [copy-width [800 1200 1600]
                         :when (or (= copy-width 800)
                                   (> width (case copy-width 1200 800 1600 1200)))]
                     [(str url ".w" copy-width ".webp") (min width copy-width)])]
        {:src     (first (last copies))
         :src-set (str/join ", " (for [[copy-url copy-width] copies]
                                   (str copy-url " " copy-width "w")))
         :sizes   page-image-sizes
         :width   width
         :height  height})
      {:src src})
    {:loading  "lazy"
     :decoding "async"}
    overrides)))

(defn english-only-notice
  "Shown above an article that has no Arabic version, on the Arabic site."
  []
  [:div.container.english-only-notice {:lang "ar" :dir "rtl"}
   [:p "هذه المقالة متوفرة باللغة الإنجليزية فقط."]])

(defn image
  [src alt caption]
  [:figure.image
   ;; The link opens the full-size original; the image's alt text names it
   [:a {:href src} [:img (img-attrs src {:alt alt})]]
   (when-not (str/blank? caption)
     [:figcaption caption])])
