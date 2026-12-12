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
                    :grid "#e7ebf2" :ink "#2346a8" :hl "#ffc400" :apart "#7c3aed"
                    :peak "#16a34a" :trough "#dc2626"})

(def ^:private apart-pattern
  (str "<defs><pattern id=\"apart-hatch\" width=\"9\" height=\"9\" patternUnits=\"userSpaceOnUse\" patternTransform=\"rotate(45)\">"
       "<rect width=\"9\" height=\"9\" fill=\"" (:apart pal) "\" fill-opacity=\"0.09\"/>"
       "<rect width=\"3\" height=\"9\" fill=\"" (:apart pal) "\" fill-opacity=\"0.45\"/></pattern></defs>"))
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

(defn- axes [g {:keys [start-label end-label months]} one]
  (let [y0 (geo/y g 0)]
    (str
     "<rect x=\"" M "\" y=\"" (:top g) "\" width=\"" (- W (* 2 M)) "\" height=\"" (- (:bottom g) (:top g))
     "\" rx=\"10\" fill=\"" (:chart pal) "\" stroke=\"" (:line pal) "\"/>"
     (apply str (for [u (if months (map :u0 (rest months)) (map #(/ % 10) (range 1 10)))]
                  (str "<line x1=\"" (geo/x g u) "\" y1=\"" (:t g) "\" x2=\"" (geo/x g u) "\" y2=\"" (:b g) "\" stroke=\"" (:grid pal) "\"/>")))
     (apply str (for [{:keys [label u0 u1]} months]
                  (T (geo/x g (/ (+ u0 u1) 2)) (- (:b g) 8) 13 (:muted pal) label "text-anchor=\"middle\"")))
     (apply str (for [v [1 0.5 -0.5 -1]]
                  (str "<line x1=\"" (:l g) "\" y1=\"" (geo/y g v) "\" x2=\"" (:r g) "\" y2=\"" (geo/y g v) "\" stroke=\"" (:grid pal) "\"/>")))
     "<line x1=\"" (:l g) "\" y1=\"" (:t g) "\" x2=\"" (:l g) "\" y2=\"" (:b g) "\" stroke=\"" (:muted pal) "\" stroke-width=\"1.5\"/>"
     "<line x1=\"" (:l g) "\" y1=\"" y0 "\" x2=\"" (- (:r g) 8) "\" y2=\"" y0 "\" stroke=\"" (:muted pal) "\" stroke-width=\"1.5\"/>"
     "<path d=\"M" (:r g) " " y0 " l-11 -6 v12 z\" fill=\"" (:muted pal) "\"/>"
     (apply str (for [[v e] [[1 "🙂"] [0 "😐"] [-1 "🙁"]]]
                  (str "<text x=\"" (+ M 32) "\" y=\"" (+ (geo/y g v) 11) "\" font-size=\"30\" text-anchor=\"middle\" font-family=\"" emoji-font "\">" e "</text>")))
     (T (+ (:l g) 8) (+ y0 21) 14 (:muted pal) (one (if (str/blank? start-label) "Start" start-label) 14 420))
     (T (- (:r g) 10) (+ y0 21) 14 (:muted pal) (or end-label "Now") "text-anchor=\"end\""))))

(declare region-mark)

(defn- band-pattern
  "Horizontal stripes for the band over everyone's highest (`:peaks`) or lowest (`:troughs`) moment."
  [kind]
  (let [c ((if (= kind :peaks) :peak :trough) pal)]
    (str "<defs><pattern id=\"" (name kind) "-hatch\" width=\"9\" height=\"9\" patternUnits=\"userSpaceOnUse\">"
         "<rect width=\"9\" height=\"9\" fill=\"" c "\" fill-opacity=\"0.07\"/>"
         "<rect width=\"9\" height=\"3\" fill=\"" c "\" fill-opacity=\"0.3\"/></pattern></defs>")))

(defn- kind-color
  "An area's outline and number colour: dark for close together, purple for furthest apart,
  green and red for the highest and lowest bands."
  [kind]
  (case kind :apart (:apart pal) :peaks (:peak pal) :troughs (:trough pal) (:fg pal)))

(defn- band? [{:keys [kind]}] (contains? #{:peaks :troughs} kind))

(defn- overlay-body [{:keys [legend curves regions grid numbered]} one]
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
     (when (some #(= :apart (:kind %)) regions) apart-pattern)
     (apply str (for [k [:peaks :troughs] :when (some #(= k (:kind %)) regions)] (band-pattern k)))
     (axes g "Each person's own start" one)
     ;; Bands first, under the other areas
     (apply str (for [reg (sort-by (comp not band?) regions) [j r] (:cells reg)]
                  (str "<rect x=\"" (fx (+ (:l g) (* j cw))) "\" y=\"" (fx (+ (:t g) (* r ch))) "\" width=\"" (fx (+ cw 0.5))
                       "\" height=\"" (fx (+ ch 0.5))
                       (case (:kind reg)
                         :apart "\" fill=\"url(#apart-hatch)\"/>"
                         (:peaks :troughs) (str "\" fill=\"url(#" (name (:kind reg)) "-hatch)\"/>")
                         (str "\" fill=\"" (:hl pal) "\" fill-opacity=\"0.38\"/>")))))
     (apply str (for [{:keys [color pins]} curves]
                  (str (when-let [c (make-curve pins)]
                         (str "<path d=\"" (curve-path c g 220) "\" fill=\"none\" stroke=\"" color "\" stroke-width=\"3\" stroke-linecap=\"round\"/>"))
                       (apply str (for [p pins]
                                    (str "<circle cx=\"" (geo/x g (:u p)) "\" cy=\"" (geo/y g (:v p)) "\" r=\"4.5\" fill=\"" color "\"/>"))))))
     (when numbered
       (apply str (map-indexed (fn [i reg] (region-mark reg (inc i) g cw ch)) regions))))))

;; ---------- The Stickies in each highlight ----------

(def ^:private note-x (+ M 300))
(def ^:private note-w (- W M note-x))
(def ^:private note-size 15)
(def ^:private note-lh 20)
(def ^:private note-max-lines 16)

(defn- badge
  "An area's number in a circle, in its kind's colour."
  [cx cy n & [kind]]
  (str "<circle cx=\"" (fx cx) "\" cy=\"" (fx cy) "\" r=\"13\" fill=\"" (kind-color kind) "\" stroke=\"#ffffff\" stroke-width=\"2\"/>"
       "<text x=\"" (fx cx) "\" y=\"" (fx (+ cy 5)) "\" font-family=\"" export-font "\" font-size=\"14\" font-weight=\"700\" fill=\"#ffffff\" text-anchor=\"middle\">" n "</text>"))

(defn- region-mark
  "An area's outline, and its number at its top-left corner, matching the list of Stickies."
  [{:keys [cells kind]} n g cw ch]
  (let [has? (set cells)
        cx #(+ (:l g) (* % cw))
        cy #(+ (:t g) (* % ch))
        edges (apply str
                     (for [[j r] cells
                           :let [px (fx (cx j)) py (fx (cy r)) px2 (fx (cx (inc j))) py2 (fx (cy (inc r)))]]
                       (str (when-not (has? [j (dec r)]) (str "M" px " " py "H" px2))
                            (when-not (has? [j (inc r)]) (str "M" px " " py2 "H" px2))
                            (when-not (has? [(dec j) r]) (str "M" px " " py "V" py2))
                            (when-not (has? [(inc j) r]) (str "M" px2 " " py "V" py2)))))
        top (apply min (map second cells))
        left (apply min (for [[j r] cells :when (= r top)] j))]
    (str "<path d=\"" edges "\" fill=\"none\" stroke=\"" (kind-color kind) "\" stroke-width=\"1.6\"/>"
         (badge (geo/clamp (cx left) (+ (:l g) 14) (- (:r g) 14)) (geo/clamp (cy top) (+ (:top g) 14) (- (:bottom g) 14)) n kind))))

(defn- header-row
  "A highlight's number and summary, starting a block in the list."
  [{:keys [n title detail kind]} one continued]
  {:h 50 :header true
   :draw (fn [y]
           (str (badge (+ M 13) (+ y 26) n kind)
                "<text x=\"" (+ M 36) "\" y=\"" (+ y 32) "\" font-family=\"" export-font "\" font-size=\"18\" fill=\"" (:fg pal) "\">"
                "<tspan font-weight=\"700\">" (esc (one (str title (when continued " (continued)")) 18 560 700)) "</tspan>"
                "<tspan font-size=\"14\" fill=\"" (:muted pal) "\" dx=\"10\">" (esc (one detail 14 (- W M M 620))) "</tspan></text>"))})

(defn- person-row
  "One person in a highlight: their colour and name, then each of their Stickies there, in full."
  [{:keys [label color notes]} measure one]
  (let [boxes (reduce (fn [acc {:keys [text] :as note}]
                        (let [lines (clip (wrap text note-size (- note-w 20) measure 500) note-max-lines note-size (- note-w 20) measure 500)
                              h (+ 14 (* (count lines) note-lh))
                              y (if-let [prev (peek acc)] (+ (:y prev) (:h prev) 8) 8)]
                          (conj acc {:note note :lines lines :h h :y y})))
                      [] notes)
        h (+ 16 (if-let [b (peek boxes)] (+ (:y b) (:h b)) 28))]
    {:h h
     :draw (fn [y]
             (str "<line x1=\"" (+ M 36) "\" y1=\"" y "\" x2=\"" (- W M) "\" y2=\"" y "\" stroke=\"" (:grid pal) "\"/>"
                  "<circle cx=\"" (+ M 44) "\" cy=\"" (+ y 25) "\" r=\"7\" fill=\"" color "\"/>"
                  (T (+ M 60) (+ y 30) 15 (:fg pal) (one label 15 (- note-x M 80) 600) "font-weight=\"600\"")
                  (if (empty? boxes)
                    (T note-x (+ y 30) 14 (:muted pal) "No Sticky here: only their curve passes through." "font-style=\"italic\"")
                    (apply str
                           (for [{:keys [note lines] bh :h by :y} boxes
                                 :let [{:keys [paper edge ink]} (colors/palette (:color note))
                                       top (+ y by)]]
                             (str "<rect x=\"" (+ note-x 2) "\" y=\"" (+ top 3) "\" width=\"" note-w "\" height=\"" bh "\" fill=\"" edge "\"/>"
                                  "<rect x=\"" note-x "\" y=\"" top "\" width=\"" note-w "\" height=\"" bh "\" fill=\"" paper "\" stroke=\"" edge "\"/>"
                                  "<text font-family=\"" export-font "\" font-size=\"" note-size "\" font-weight=\"500\" fill=\"" ink "\">"
                                  (tspans lines (+ note-x 10) (+ top 7 (* note-size 0.92)) note-lh) "</text>"))))))}))

(defn- curve-only-row
  "One line naming everyone whose curve passes through the area without a Sticky near it."
  [people any-notes measure]
  (let [intro (if any-notes "Curve only, no Sticky here:" "No Stickies near this area. Curves passing through:")
        x0 (+ M 36 (measure intro 14 400) 12)
        [items _] (reduce (fn [[out x] {:keys [label color]}]
                            (let [w (+ 18 (measure label 14 600) 16)]
                              [(conj out {:x x :label label :color color}) (+ x w)]))
                          [[] x0] people)]
    {:h 40
     :draw (fn [y]
             (str "<line x1=\"" (+ M 36) "\" y1=\"" y "\" x2=\"" (- W M) "\" y2=\"" y "\" stroke=\"" (:grid pal) "\"/>"
                  (T (+ M 36) (+ y 25) 14 (:muted pal) intro "font-style=\"italic\"")
                  (apply str (for [{:keys [x label color]} items :when (< x (- W M 60))]
                               (str "<circle cx=\"" (+ x 6) "\" cy=\"" (+ y 20) "\" r=\"6\" fill=\"" color "\"/>"
                                    (T (+ x 16) (+ y 25) 14 (:fg pal) label "font-weight=\"600\""))))))}))

(defn- note-rows
  "Rows for the list: each highlight's header, a row per person with Stickies there, then one
  line for everyone whose curve only passes through."
  [highlights measure one]
  (vec (mapcat (fn [{:keys [people] :as hl}]
                 (let [{with-notes true without false} (group-by #(boolean (seq (:notes %))) people)]
                   (map #(assoc % :hl hl)
                        (concat [(header-row hl one false)]
                                (map #(person-row % measure one) with-notes)
                                (when (seq without) [(curve-only-row without (seq with-notes) measure)])
                                (when (empty? people)
                                  [(curve-only-row [{:label "everyone here is switched off" :color (:line pal)}] false measure)])))))
               highlights)))

(def ^:private list-intro
  "Numbers match outlined areas: green and red at each person's highest and lowest, purple where feelings are furthest apart, yellow where people feel alike.")

(defn- draw-rows [rows y0]
  (first (reduce (fn [[out y] {:keys [h draw header]}]
                   (let [y (if (and header (not= y y0)) (+ y 14) y)]
                     [(str out (draw y)) (+ y h)]))
                 ["" y0] rows)))

(defn- rows-height [rows]
  (reduce + (map-indexed (fn [i {:keys [h header]}] (+ h (if (and header (pos? i)) 14 0))) rows)))

(defn- gram-body [{:keys [primer stickies curve-on pins-only color sticky-colors] :as gram} measure one]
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
     (axes g gram one)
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

(defn- one-line-fn
  "(one text size max-w weight): the text on one line, cut with … if it's too wide."
  [measure]
  (fn [text size max-w & [weight]]
    (let [weight (or weight 400)]
      (or (first (clip (wrap text size max-w measure weight) 1 size max-w measure weight)) ""))))

(defn- frame
  "A whole SVG image: background, title, subtitle, `body`, and the footer."
  [{:keys [title subtitle anon exported-on]} h body one & [footer-note]]
  (str "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" W "\" height=\"" h "\" viewBox=\"0 0 " W " " h "\">"
       "<rect width=\"" W "\" height=\"" h "\" fill=\"" (:bg pal) "\"/>"
       (T M (+ M 26) 30 (:fg pal) (one title 30 (- W (* 2 M)) 700) "font-weight=\"700\"")
       (T M (+ M 52) 15 (:muted pal) (one subtitle 15 (- W (* 2 M))))
       body
       (T M (- h 20) 13 (:muted pal) (str "Emogram · exported " exported-on footer-note))
       (when anon (T (- W M) (- h 20) 13 (:muted pal) "Names removed" "text-anchor=\"end\""))
       "</svg>"))

;; ---------- Journeys ----------

(def ^:private jg-gap 16)
(def ^:private jg-pad 16)
(def ^:private jg-chart-h 130)
(def ^:private jt-row 30)
(def ^:private jt-x
  "Where each column of the shape table starts, from the left margin."
  [0 230 470 710 900 1010 1080])

(defn- mean-path-d [g mean]
  (let [n (count mean)]
    (apply str (map-indexed (fn [i v] (str (if (zero? i) "M" "L") (fx (geo/x g (/ (+ i 0.5) n))) " " (fx (geo/y g v))))
                            mean))))

(defn- journey-card
  "One group: its label, everyone's curve thin with the average thick, who is in it, and the
  average's lowest point. Returns {:h :draw (fn [h])}, h being the height it needs."
  [{:keys [title curves mean members average]} x top w measure]
  (let [inner (- w (* 2 jg-pad))
        lines (fn [text size n weight] (clip (wrap text size inner measure weight) n size inner measure weight))
        title-lines (lines title 17 2 700)
        member-lines (lines members 14 3 400)
        average-lines (lines average 13 3 400)
        cx (+ x jg-pad)
        ct (+ top jg-pad (* 22 (count title-lines)) 8)
        g {:l cx :r (+ cx inner) :t ct :b (+ ct jg-chart-h)}
        my (+ (:b g) 14 15)
        ay (+ my (* (count member-lines) 19) 6)]
    {:h (- (+ ay (* (count average-lines) 18) jg-pad) top 4)
     :draw
     (fn [h]
       (str "<rect x=\"" (fx x) "\" y=\"" top "\" width=\"" (fx w) "\" height=\"" (fx h) "\" rx=\"10\" fill=\"" (:chart pal) "\" stroke=\"" (:line pal) "\"/>"
            "<text font-family=\"" export-font "\" font-size=\"17\" font-weight=\"700\" fill=\"" (:fg pal) "\">"
            (tspans title-lines cx (+ top jg-pad 16) 22) "</text>"
            "<rect x=\"" cx "\" y=\"" ct "\" width=\"" (fx inner) "\" height=\"" jg-chart-h "\" fill=\"" (:bg pal) "\"/>"
            "<line x1=\"" cx "\" y1=\"" (fx (geo/y g 0)) "\" x2=\"" (fx (:r g)) "\" y2=\"" (fx (geo/y g 0)) "\" stroke=\"" (:line pal) "\" stroke-dasharray=\"4 4\"/>"
            (apply str (for [{:keys [color pins]} curves
                             :let [c (make-curve pins)] :when c]
                         (str "<path d=\"" (curve-path c g 80) "\" fill=\"none\" stroke=\"" color "\" stroke-width=\"2\" stroke-opacity=\"0.6\"/>")))
            "<path d=\"" (mean-path-d g mean) "\" fill=\"none\" stroke=\"" (:fg pal) "\" stroke-width=\"3.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/>"
            "<text font-family=\"" export-font "\" font-size=\"14\" fill=\"" (:fg pal) "\">"
            (tspans member-lines cx my 19) "</text>"
            "<text font-family=\"" export-font "\" font-size=\"13\" fill=\"" (:muted pal) "\">"
            (tspans average-lines cx ay 18) "</text>"))}))

(defn- journey-groups
  "The group cards side by side from `top`, all as tall as the tallest, then the caution or
  note. Returns [svg height]."
  [{:keys [groups note]} top measure one]
  (let [n (count groups)
        w (when (pos? n) (min 420 (/ (- W (* 2 M) (* jg-gap (dec n))) n)))
        cards (map-indexed (fn [i gr] (journey-card gr (+ M (* i (+ w jg-gap))) top w measure)) groups)
        h (reduce max 0 (map :h cards))]
    [(str (apply str (map #((:draw %) h) cards))
          (when note (T M (+ top h (if (pos? n) 26 18)) 14 (:muted pal) (one note 14 (- W (* 2 M))))))
     (+ h (if note 34 0))]))

(defn- journey-table
  "The shape table's header row at `top`, then `rows` below it."
  [headings rows top one]
  (let [col-w (fn [i] (- (get jt-x (inc i) (- W M M)) (get jt-x i) 16))
        cell (fn [i y text color weight]
               (let [x (+ M (get jt-x i) (if (zero? i) 20 0))]
                 (T x y 14 color (one text 14 (- (col-w i) (if (zero? i) 20 0)) weight) (when (= weight 600) "font-weight=\"600\""))))]
    (str (apply str (map-indexed (fn [i h] (cell i (+ top 20) h (:muted pal) 600)) headings))
         "<line x1=\"" M "\" y1=\"" (+ top jt-row) "\" x2=\"" (- W M) "\" y2=\"" (+ top jt-row) "\" stroke=\"" (:line pal) "\"/>"
         (apply str (map-indexed
                     (fn [r {:keys [label color cells]}]
                       (let [y (+ top (* (inc r) jt-row))]
                         (str (when (pos? r) (str "<line x1=\"" M "\" y1=\"" y "\" x2=\"" (- W M) "\" y2=\"" y "\" stroke=\"" (:grid pal) "\"/>"))
                              "<circle cx=\"" (+ M 6) "\" cy=\"" (+ y 15) "\" r=\"6\" fill=\"" color "\"/>"
                              (cell 0 (+ y 20) label (:fg pal) 600)
                              (apply str (map-indexed (fn [i c] (cell (inc i) (+ y 20) c (:fg pal) 400)) cells)))))
                     rows)))))

(def ^:private journey-intro
  "A dip is a fall of at least 0.25 followed by a rise of at least 0.25. Recovered is how far their feeling at the end is above their lowest point.")

(defn- journey-parts
  "The groups and where the shape table's header row goes: {:svg :table-top}."
  [input measure one]
  (let [top (+ M 84)
        [groups-svg gh] (journey-groups input top measure one)
        ty (+ top gh (if (pos? gh) 28 0))]
    {:svg (str groups-svg
               (T M (+ ty 22) 22 (:fg pal) "Each person's shape" "font-weight=\"700\"")
               (T M (+ ty 48) 14 (:muted pal) (one journey-intro 14 (- W (* 2 M)))))
     :table-top (+ ty 66)}))

(defn- journeys-svg
  "Journeys on one image, as tall as the table needs."
  [{:keys [headings rows] :as input} measure one]
  (let [{:keys [svg table-top]} (journey-parts input measure one)
        h (+ table-top (* (inc (count rows)) jt-row) 56)]
    (frame input h (str svg (journey-table headings rows table-top one)) one)))

(defn- with-notes? [{:keys [kind with-notes highlights]}]
  (and (= kind :overlay) with-notes (seq highlights)))

(defn build-export-svg
  "input is a Gram {:kind :gram :title :subtitle :anon :exported-on :primer :start-label
  :stickies :curve-on :pins-only :color :sticky-colors}, which for a Retrogram also has
  :end-label and :months ({:label :u0 :u1} each), or the Overlay {:kind :overlay
  :title :subtitle :anon :exported-on :legend :curves :regions :grid}. An Overlay with
  :with-notes and :highlights [{:n :title :detail :people [{:label :color :notes [{:text :color}]}]}]
  numbers each area and lists its Stickies below the chart, unless :notes-below is false."
  ([input measure] (build-export-svg input measure {}))
  ([{:keys [kind highlights] :as input} measure {:keys [notes-below] :or {notes-below true}}]
   (let [one (one-line-fn measure)
         notes (with-notes? input)
         chart #(if (= kind :overlay)
                  (overlay-body (assoc input :numbered notes) one)
                  (gram-body input measure one))]
     (cond
       (= kind :journeys) (journeys-svg input measure one)
       (and notes notes-below)
       (let [rows (note-rows highlights measure one)
             top (+ H 8)
             h (+ top 76 (rows-height rows) 56)]
         (frame input h
                (str (chart)
                     "<line x1=\"" M "\" y1=\"" (- H 30) "\" x2=\"" (- W M) "\" y2=\"" (- H 30) "\" stroke=\"" (:line pal) "\"/>"
                     (T M (+ top 28) 22 (:fg pal) "Stickies in each highlight" "font-weight=\"700\"")
                     (T M (+ top 54) 14 (:muted pal) list-intro)
                     (draw-rows rows (+ top 76)))
                one))
       :else (frame input H (chart) one)))))

(def page-size
  "Each PDF page after the chart, in the export's units: A4 landscape at the chart's width."
  {:W W :H (js/Math.round (/ W 1.4142))})

(defn- journey-pages
  "Journeys as PDF pages: the groups and as much of the table as fits the first page, then
  the rest of the table, its header repeated on each page."
  [{:keys [headings rows] :as input} measure one]
  (let [{:keys [svg table-top]} (journey-parts input measure one)
        first-n (max 0 (dec (js/Math.floor (/ (- H table-top 40) jt-row))))
        ph (:H page-size)
        top (+ M 76)
        per (dec (js/Math.floor (/ (- ph top 50) jt-row)))
        [head more] (split-at first-n rows)
        later (partition-all per more)
        n (inc (count later))
        footer #(when (> n 1) (str " · page " % " of " n))]
    (into [(frame input H (str svg (journey-table headings head table-top one)) one (footer 1))]
          (map-indexed (fn [i rs]
                         (frame (assoc input :subtitle "Each person's shape (continued)") ph
                                (journey-table headings rs top one) one (footer (+ i 2))))
                       later))))

(defn build-export-pages
  "The PDF's pages as SVGs: the chart first, then (for an Overlay with :with-notes) the
  Stickies in each highlight, as many pages as they need. A highlight split across pages
  repeats its header."
  [input measure]
  (let [one (one-line-fn measure)]
    (cond
      (= :journeys (:kind input)) (journey-pages input measure one)
      (not (with-notes? input)) [(build-export-svg input measure {:notes-below false})]
      :else
      (let [chart (build-export-svg input measure {:notes-below false})
            ph (:H page-size)
            top (+ M 76)
            avail (- ph top 50)
            rows (note-rows (:highlights input) measure one)
            ;; Pack rows into pages; never leave a header alone at the bottom of a page.
            pages (loop [[row & more :as rows] rows pages [] cur [] used 0]
                    (if-not row
                      (cond-> pages (seq cur) (conj cur))
                      (let [need (+ (:h row) (if (and (:header row) (seq cur)) 14 0)
                                    (if (:header row) (:h (first more) 0) 0))]
                        ;; A page holding only a header takes the next row whatever its height.
                        (if (and (some (complement :header) cur) (> (+ used need) avail))
                          (let [carry (when-not (:header row) [(assoc (header-row (:hl row) one true) :hl (:hl row))])]
                            (recur rows (conj pages cur) (vec carry) (rows-height carry)))
                          (let [cur (conj cur row)]
                            (recur more pages cur (rows-height cur)))))))
            n (inc (count pages))]
        (into [chart]
              (map-indexed
               (fn [i rows]
                 (frame (assoc input :subtitle (str "Stickies in each highlight · " list-intro)) ph
                        (draw-rows rows top) one (str " · page " (+ i 2) " of " n)))
               pages))))))

(defn- pad2 [n] (if (< n 10) (str "0" n) (str n)))

(defn export-file-name
  "File name like emogram-overlay-names-removed-2026-11-28.png"
  ([base anon ext] (export-file-name base anon ext (js/Date.)))
  ([base anon ext date]
   (let [d (str (.getFullYear date) "-" (pad2 (inc (.getMonth date))) "-" (pad2 (.getDate date)))
         slug (-> (str/lower-case base) (str/replace #"[^a-z0-9]+" "-") (str/replace #"^-|-$" ""))]
     (str "emogram-" (if (str/blank? slug) "gram" slug) (when anon "-names-removed") "-" d "." ext))))
