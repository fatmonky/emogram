(ns emogram.gram.geometry
  "Chart coordinates. Every Gram is the same width (decision from the Overlay grilling), so
  the editor works in fixed chart units and scales them to the screen. Sticky sizes and
  offsets are stored in these units, which keeps a Gram looking the same on any laptop.

  A Sticky's pin is (u, v): u runs 0 (the Interviewee's own start) to 1 (now); v runs -1
  (unhappy) through 0 (neutral) to 1 (smiley).")

(def chart {:W 1200 :H 680})

(defn clamp [x a b] (max a (min b x)))

(defn make-geom
  "A chart area of W x H with padding. Use `x`, `y`, `u-at` and `v-at` to convert."
  ([W H] (make-geom W H {}))
  ([W H {:keys [l r t b] :or {l 64 r 18 t 18 b 18}}]
   {:W W :H H :l l :r (- W r) :t t :b (- H b)}))

(defn x "Chart x for time u." [{:keys [l r]} u] (+ l (* u (- r l))))
(defn y "Chart y for feeling v." [{:keys [t b]} v] (+ t (* (/ (- 1 v) 2) (- b t))))
(defn u-at "Time u at chart x." [{:keys [l r]} px] (/ (- px l) (- r l)))
(defn v-at "Feeling v at chart y." [{:keys [t b]} py] (- 1 (/ (* 2 (- py t)) (- b t))))

(def chart-geom (make-geom (:W chart) (:H chart)))

(def default-sticky {:w 150 :h 88})
(def ^:private gap 12)

(defn default-offset
  "Where a new note sits next to its pin, flipped away from the chart's edges."
  [u v w h]
  {:ox (if (> u 0.68) (- (- w) gap) gap)
   :oy (if (> v 0.45) gap (- (- h) gap))})

(defn box-rect
  "The note's box in chart units, kept inside the chart: pin (px, py), box (bx, by, w, h)."
  ([s] (box-rect s chart-geom))
  ([{:keys [u v w h ox oy]} g]
   (let [w (min w (- (:W g) 4))
         h (min h (- (:H g) 4))
         px (x g u)
         py (y g v)]
     {:px px :py py :w w :h h
      :bx (clamp (+ px ox) 2 (- (:W g) w 2))
      :by (clamp (+ py oy) 2 (- (:H g) h 2))})))

(defn connector-end
  "The end of the line from the pin to the nearest edge of its note, or nil if they touch."
  [{:keys [px py bx by w h]}]
  (let [ex (clamp px bx (+ bx w))
        ey (clamp py by (+ by h))]
    (when-not (< (js/Math.hypot (- ex px) (- ey py)) 6)
      {:x ex :y ey})))
