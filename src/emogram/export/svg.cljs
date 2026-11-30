(ns emogram.export.svg
  "Builds a standalone SVG of a Gram or the Overlay at a fixed size, so an export looks the
  same whatever screen it was made on. PNG, JPG and PDF are drawn from this SVG.
  Exports always use a light palette and a system font."
  (:require [clojure.string :as str]
            [emogram.export.text :refer [clip esc fit-text wrap]]
            [emogram.gram.curve :refer [curve-path make-curve]]
            [emogram.gram.geometry :as geo]
            [emogram.gram.sticky-colors :as colors]))

(def export-size {:W 1400 :H 900})
(def ^:private W (:W export-size))
(def ^:private H (:H export-size))
(def ^:private M 48)
(def ^:private pal {:bg "#f4f6f9" :chart "#ffffff" :fg "#1b2030" :muted "#5b6377" :line "#d6dbe5"
                    :grid "#e7ebf2" :ink "#2346a8" :hl "#ffc400"})
(def export-font "'Helvetica Neue', Helvetica, Arial, sans-serif")
(def ^:private emoji-font "'Apple Color Emoji', 'Segoe UI Emoji', 'Noto Color Emoji', sans-serif")

(defn- fx [n] (.toFixed n 1))

(defn- T [px py size fill text & [extra]]
  (str "<text x=\"" px "\" y=\"" py "\" font-family=\"" export-font "\" font-size=\"" size "\" fill=\"" fill "\" "
       (or extra "") ">" (esc text) "</text>"))

(defn- tspans [lines px y0 lh]
  (apply str (map-indexed (fn [i l] (str "<tspan x=\"" px "\" y=\"" (fx (+ y0 (* i lh))) "\">" (esc l) "</tspan>")) lines)))

(defn- panel-geom [top bottom]
  (assoc (geo/make-geom W H {:l (+ M 64) :r (+ M 22) :t 0 :b 0})
         :t (+ top 22) :b (- bottom 22) :top top :bottom bottom))

(defn- axes [g start-label one]
  (let [y0 (geo/y g 0)]
    (str
     "<rect x=\"" M "\" y=\"" (:top g) "\" width=\"" (- W (* 2 M)) "\" height=\"" (- (:bottom g) (:top g))
     "\" rx=\"10\" fill=\"" (:chart pal) "\" stroke=\"" (:line pal) "\"/>"
     (apply str (for [i (range 1 10)]
                  (str "<line x1=\"" (geo/x g (/ i 10)) "\" y1=\"" (:t g) "\" x2=\"" (geo/x g (/ i 10)) "\" y2=\"" (:b g) "\" stroke=\"" (:grid pal) "\"/>")))
     (apply str (for [v [1 0.5 -0.5 -1]]
                  (str "<line x1=\"" (:l g) "\" y1=\"" (geo/y g v) "\" x2=\"" (:r g) "\" y2=\"" (geo/y g v) "\" stroke=\"" (:grid pal) "\"/>")))
     "<line x1=\"" (:l g) "\" y1=\"" (:t g) "\" x2=\"" (:l g) "\" y2=\"" (:b g) "\" stroke=\"" (:muted pal) "\" stroke-width=\"1.5\"/>"
     "<line x1=\"" (:l g) "\" y1=\"" y0 "\" x2=\"" (- (:r g) 8) "\" y2=\"" y0 "\" stroke=\"" (:muted pal) "\" stroke-width=\"1.5\"/>"
     "<path d=\"M" (:r g) " " y0 " l-11 -6 v12 z\" fill=\"" (:muted pal) "\"/>"
     (apply str (for [[v e] [[1 "🙂"] [0 "😐"] [-1 "🙁"]]]
                  (str "<text x=\"" (+ M 32) "\" y=\"" (+ (geo/y g v) 11) "\" font-size=\"30\" text-anchor=\"middle\" font-family=\"" emoji-font "\">" e "</text>")))
     (T (+ (:l g) 8) (+ y0 21) 14 (:muted pal) (one (if (str/blank? start-label) "Start" start-label) 14 420))
     (T (- (:r g) 10) (+ y0 21) 14 (:muted pal) "Now" "text-anchor=\"end\""))))

(defn- overlay-body [{:keys [legend curves regions grid]} one]
  (let [col-w (/ (- W (* 2 M)) 3)
        ly (+ M 84)
        g (panel-geom (+ ly (* (js/Math.ceil (/ (count legend) 3)) 26) 2) (- H 46))
        cw (/ (- (:r g) (:l g)) (:cols grid))
        ch (/ (- (:b g) (:t g)) (:rows grid))]
    (str
     (apply str (map-indexed
                 (fn [i {:keys [label color start]}]
                   (let [px (+ M (* (mod i 3) col-w))
                         py (+ ly (* (quot i 3) 26))]
                     (str "<circle cx=\"" (+ px 7) "\" cy=\"" (- py 5) "\" r=\"7\" fill=\"" color "\"/>"
                          (T (+ px 22) py 15 (:fg pal) (one (str label " · starts \"" start "\"") 15 (- col-w 36))))))
                 legend))
     (axes g "Each person's own start" one)
     (apply str (for [reg regions [j r] (:cells reg)]
                  (str "<rect x=\"" (fx (+ (:l g) (* j cw))) "\" y=\"" (fx (+ (:t g) (* r ch))) "\" width=\"" (fx (+ cw 0.5))
                       "\" height=\"" (fx (+ ch 0.5)) "\" fill=\"" (:hl pal) "\" fill-opacity=\"0.38\"/>")))
     (apply str (for [{:keys [color pins]} curves]
                  (str (when-let [c (make-curve pins)]
                         (str "<path d=\"" (curve-path c g 220) "\" fill=\"none\" stroke=\"" color "\" stroke-width=\"3\" stroke-linecap=\"round\"/>"))
                       (apply str (for [p pins]
                                    (str "<circle cx=\"" (geo/x g (:u p)) "\" cy=\"" (geo/y g (:v p)) "\" r=\"4.5\" fill=\"" color "\"/>")))))))))

(defn- gram-body [{:keys [primer start-label stickies curve-on pins-only color sticky-colors]} measure one]
  (let [pw (- W (* 2 M) 32)
        py (+ M 70)
        pl (clip (wrap primer 16 pw measure) 3 16 pw measure)
        ph (+ 30 (* (count pl) 22))
        g (panel-geom (+ py ph 14) (- H 46))
        cg geo/chart-geom
        ;; Scale note sizes from the editor's chart units into the export's chart area.
        k (geo/clamp (min (/ (- (:r g) (:l g)) (- (:r cg) (:l cg))) (/ (- (:b g) (:t g)) (- (:b cg) (:t cg)))) 0.6 1.8)
        boxes (for [s (sort-by :z stickies)]
                (let [r (geo/box-rect (-> s (update :w * k) (update :h * k) (update :ox * k) (update :oy * k)) g)
                      ;; keep notes inside the chart panel
                      r (assoc r
                               :by (geo/clamp (:by r) (+ (:top g) 6) (- (:bottom g) 6 (:h r)))
                               :bx (geo/clamp (:bx r) (+ M 6) (- W M 6 (:w r))))]
                  {:s s :r r :shown (and (not (str/blank? (:text s))) (not (:hidden s)) (not pins-only))}))]
    (str
     "<rect x=\"" M "\" y=\"" py "\" width=\"" (- W (* 2 M)) "\" height=\"" ph "\" rx=\"8\" fill=\"" (:chart pal) "\" stroke=\"" (:line pal) "\"/>"
     "<rect x=\"" M "\" y=\"" py "\" width=\"5\" height=\"" ph "\" fill=\"" (:ink pal) "\"/>"
     (T (+ M 18) (+ py 20) 11 (:muted pal) "PRIMER" "letter-spacing=\"1.2\"")
     "<text font-family=\"" export-font "\" font-size=\"16\" fill=\"" (:fg pal) "\">" (tspans pl (+ M 18) (+ py 42) 22) "</text>"
     (axes g start-label one)
     (when curve-on
       (when-let [c (make-curve stickies)]
         (str "<path d=\"" (curve-path c g 220) "\" fill=\"none\" stroke=\"" color "\" stroke-width=\"4\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/>")))
     (apply str (for [{:keys [r shown]} boxes
                      :let [end (when shown (geo/connector-end r))]
                      :when end]
                  (str "<line x1=\"" (:px r) "\" y1=\"" (:py r) "\" x2=\"" (:x end) "\" y2=\"" (:y end)
                       "\" stroke=\"" (:muted pal) "\" stroke-width=\"1.5\" stroke-dasharray=\"5 4\"/>")))
     (apply str (for [{:keys [s r shown]} boxes
                      :when shown
                      :let [{:keys [paper edge ink]} (colors/palette (get sticky-colors (:id s)))
                            {:keys [bx by w h]} r
                            fit (fit-text (:text s) r measure)]]
                  (str "<rect x=\"" (+ bx 3) "\" y=\"" (+ by 4) "\" width=\"" w "\" height=\"" h "\" fill=\"" edge "\"/>"
                       "<rect x=\"" bx "\" y=\"" by "\" width=\"" w "\" height=\"" h "\" fill=\"" paper "\" stroke=\"" edge "\"/>"
                       "<text font-family=\"" export-font "\" font-size=\"" (:size fit) "\" font-weight=\"500\" fill=\"" ink "\">"
                       (tspans (:lines fit) (+ bx 9) (+ by 9 (* (:size fit) 0.92)) (:line-height fit)) "</text>")))
     (apply str (for [{:keys [r]} boxes]
                  (str "<circle cx=\"" (:px r) "\" cy=\"" (:py r) "\" r=\"7\" fill=\"" color "\" stroke=\"#ffffff\" stroke-width=\"3\"/>"))))))

(defn build-export-svg
  "input is a Gram {:kind :gram :title :subtitle :anon :exported-on :primer :start-label
  :stickies :curve-on :pins-only :color :sticky-colors} or the Overlay {:kind :overlay
  :title :subtitle :anon :exported-on :legend :curves :regions :grid}."
  [{:keys [kind title subtitle anon exported-on] :as input} measure]
  (let [one (fn [text size max-w & [weight]]
              (let [weight (or weight 400)]
                (or (first (clip (wrap text size max-w measure weight) 1 size max-w measure weight)) "")))]
    (str "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" W "\" height=\"" H "\" viewBox=\"0 0 " W " " H "\">"
         "<rect width=\"" W "\" height=\"" H "\" fill=\"" (:bg pal) "\"/>"
         (T M (+ M 26) 30 (:fg pal) (one title 30 (- W (* 2 M)) 700) "font-weight=\"700\"")
         (T M (+ M 52) 15 (:muted pal) (one subtitle 15 (- W (* 2 M))))
         (if (= kind :overlay) (overlay-body input one) (gram-body input measure one))
         (T M (- H 20) 13 (:muted pal) (str "Emogram · exported " exported-on))
         (when anon (T (- W M) (- H 20) 13 (:muted pal) "Names removed" "text-anchor=\"end\""))
         "</svg>")))

(defn- pad2 [n] (if (< n 10) (str "0" n) (str n)))

(defn export-file-name
  "File name like emogram-overlay-names-removed-2026-11-28.png"
  ([base anon ext] (export-file-name base anon ext (js/Date.)))
  ([base anon ext date]
   (let [d (str (.getFullYear date) "-" (pad2 (inc (.getMonth date))) "-" (pad2 (.getDate date)))
         slug (-> (str/lower-case base) (str/replace #"[^a-z0-9]+" "-") (str/replace #"^-|-$" ""))]
     (str "emogram-" (if (str/blank? slug) "gram" slug) (when anon "-names-removed") "-" d "." ext))))
