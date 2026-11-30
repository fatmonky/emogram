(ns emogram.client.export
  "The Export dialog: a preview, then PNG, JPG, SVG or PDF, with a name-free version where
  that makes sense. Every format is drawn from the same standalone SVG."
  (:require ["jspdf" :refer [jsPDF]]
            ["react" :as react]
            [emogram.client.ui :refer [field]]
            [emogram.export.svg :as svg]
            [promesa.core :as p]))

(def ^:private formats ["png" "jpg" "svg" "pdf"])

(defonce ^:private ctx (atom nil))

(defn canvas-measure
  "Measures text with the same system font the export uses."
  [text size & [weight]]
  (let [^js c (or @ctx (reset! ctx (.getContext (.createElement js/document "canvas") "2d")))]
    (set! (.-font c) (str (or weight 400) " " size "px " svg/export-font))
    (.-width (.measureText c text))))

(defn svg-data-url [s] (str "data:image/svg+xml;charset=utf-8," (js/encodeURIComponent s)))

(defn- rasterize
  "A promise of a canvas with the SVG drawn on white, at twice its size."
  [s]
  (p/create
   (fn [resolve reject]
     (let [img (js/Image.)
           {:keys [W H]} svg/export-size]
       (set! (.-onload img)
             (fn []
               (let [c (.createElement js/document "canvas")
                     _ (set! (.-width c) (* 2 W))
                     _ (set! (.-height c) (* 2 H))
                     x (.getContext c "2d")]
                 (set! (.-fillStyle x) "#ffffff")
                 (.fillRect x 0 0 (.-width c) (.-height c))
                 (.drawImage x img 0 0 (.-width c) (.-height c))
                 (resolve c))))
       (set! (.-onerror img) #(reject (js/Error. "Couldn't draw the image.")))
       (set! (.-src img) (svg-data-url s))))))

(defn- to-blob [^js c type]
  (p/create (fn [resolve reject] (.toBlob c #(if % (resolve %) (reject (js/Error. "Couldn't encode the image."))) type 0.92))))

(defn render-export
  "A promise of the file, as a Blob."
  [s fmt]
  (if (= fmt "svg")
    (p/resolved (js/Blob. #js [s] #js {:type "image/svg+xml"}))
    (p/let [c (rasterize s)]
      (case fmt
        "png" (to-blob c "image/png")
        "jpg" (to-blob c "image/jpeg")
        ;; PDF: the image on an A4 landscape page, with a margin.
        "pdf" (let [doc (jsPDF. #js {:orientation "landscape" :unit "pt" :format "a4"})
                    pw (.. doc -internal -pageSize (getWidth))
                    ph (.. doc -internal -pageSize (getHeight))
                    w (- pw 48)
                    h (/ (* w (:H svg/export-size)) (:W svg/export-size))]
                (.addImage doc c "PNG" 24 (/ (- ph h) 2) w h)
                (.output doc "blob"))))))

(defn download! [blob filename]
  (let [url (js/URL.createObjectURL blob)
        a (.createElement js/document "a")]
    (set! (.-href a) url)
    (set! (.-download a) filename)
    (.append js/document.body a)
    (.click a)
    (.remove a)
    (js/setTimeout #(js/URL.revokeObjectURL url) 5000)))

(defn- export-body [{:keys [items initial-key on-close]}]
  (let [[k set-k] (react/useState initial-key)
        [fmt set-fmt] (react/useState "png")
        [anon-wanted set-anon] (react/useState false)
        [status set-status] (react/useState "")
        [busy set-busy] (react/useState false)
        item (or (some #(when (= k (:key %)) %) items) (first items))
        anon (and anon-wanted (:anon-allowed item))
        s (react/useMemo #(svg/build-export-svg ((:build item) anon) canvas-measure) #js [item anon])
        filename (svg/export-file-name ((:file-base item) anon) anon fmt)
        save (fn []
               (set-busy true)
               (set-status "Preparing the file…")
               (-> (p/let [blob (render-export s fmt)]
                     (download! blob filename)
                     (set-status (str "Saved " filename)))
                   (p/catch #(set-status "Something went wrong making the file. Try another format."))
                   (p/finally (fn [& _] (set-busy false)))))]
    [:div.exp-wrap
     [:div.exp-head
      [:h2 {:id "exp-title"} "Export"]
      [:button.btn.quiet {:type "button" :on-click on-close} "Close"]]
     [:div.exp-body
      [:img.exp-preview {:src (svg-data-url s) :alt "Preview of the exported image"}]
      [:div.stack
       (when (> (count items) 1)
         [field {:label "What to export"}
          (into [:select {:value (:key item) :on-change #(set-k (.. % -target -value))}]
                (for [i items] ^{:key (:key i)} [:option {:value (:key i)} (:label i)]))])
       (into [:fieldset.fmt [:legend "Format"]]
             (for [f formats]
               ^{:key f} [:label
                          [:input {:type "radio" :name "exp-fmt" :value f :checked (= fmt f) :on-change #(set-fmt f)}]
                          [:span (.toUpperCase f)]]))
       (when (:anon-allowed item)
         [:label.check
          [:input {:type "checkbox" :checked anon-wanted :on-change #(set-anon (.. % -target -checked))}]
          [:span "Remove names, for sharing with a client"]])
       [:p.small.muted.mono {:style {:overflow-wrap "anywhere"}} filename]
       [:button.btn.primary {:type "button" :disabled busy :on-click save} "Save file"]
       [:p.small {:role "status"} status]
       [:p.small.muted "Exports match the screen: hidden notes stay hidden, and the curve appears only once it's drawn. A PDF is a picture on an A4 page. Very long notes are cut off with \"…\"."]]]]))

(defn export-button
  "Opens the Export dialog. Each item is {:key :label :anon-allowed :file-base (fn [anon])
  :build (fn [anon] export-input)}; see emogram.export.svg for the input."
  [{:keys [items initial-key class] :or {class "btn"}}]
  (let [dialog (react/useRef nil)
        [open set-open] (react/useState false)]
    [:<>
     [:button {:type "button" :class class
               :on-click (fn []
                           (set-open true)
                           (js/requestAnimationFrame #(some-> (.-current dialog) .showModal)))}
      "Export"]
     [:dialog.exp {:ref dialog :on-close #(set-open false) :aria-labelledby "exp-title"}
      (when open
        [export-body {:items items :initial-key (or initial-key (:key (first items)))
                      :on-close #(some-> (.-current dialog) .close)}])]]))
