(ns emogram.client.gram.board
  "The Gram chart: axes, the curve, and the Stickies with their pins. Editable for the
  Interviewee; read-only (with picking) for the Researcher and the walkthrough example."
  (:require ["react" :as react]
            [clojure.string :as str]
            [emogram.client.gram.fit :refer [fit-font!]]
            [emogram.gram.curve :refer [curve-path make-curve]]
            [emogram.gram.geometry :as geo :refer [clamp]]
            [emogram.gram.sticky-colors :as colors]))

(def ^:private g geo/chart-geom)
(def ^:private W (:W geo/chart))
(def ^:private H (:H geo/chart))
(def ^:private intro-step 450)

(defn- blank? [s] (str/blank? s))

(defn- axes
  "The chart's lines and labels. With `months` ({:label :u0 :u1} each, for a Retrogram), a
  line where each month starts and its name along the bottom, in place of the tenths."
  [{:keys [start-label end-label months today-u]}]
  (let [y0 (geo/y g 0)
        label (if (blank? start-label) "Your start" (str/trim start-label))]
    [:g
     (if months
       (for [{:keys [u0]} (rest months)]
         ^{:key u0} [:line.grid {:x1 (geo/x g u0) :y1 (:t g) :x2 (geo/x g u0) :y2 (:b g)}])
       (for [i (range 9)]
         ^{:key i} [:line.grid {:x1 (geo/x g (/ (inc i) 10)) :y1 (:t g) :x2 (geo/x g (/ (inc i) 10)) :y2 (:b g)}]))
     (for [v [1 0.5 -0.5 -1]]
       ^{:key v} [:line.grid {:x1 (:l g) :y1 (geo/y g v) :x2 (:r g) :y2 (geo/y g v)}])
     (for [{:keys [label u0 u1]} months]
       ^{:key label} [:text.lab.month {:x (geo/x g (/ (+ u0 u1) 2)) :y (- (:b g) 10) :text-anchor "middle"} label])
     (when today-u
       [:g.today
        [:line {:x1 (geo/x g today-u) :y1 (:t g) :x2 (geo/x g today-u) :y2 (:b g)}]
        [:text.lab {:x (geo/x g today-u) :y (+ (:t g) 14) :text-anchor (if (> today-u 0.9) "end" "middle")
                    :dx (if (> today-u 0.9) -6 0)} "Today"]])
     [:line.axis {:x1 (:l g) :y1 (:t g) :x2 (:l g) :y2 (:b g)}]
     [:line.axis {:x1 (:l g) :y1 y0 :x2 (- (:r g) 8) :y2 y0}]
     [:path.axis-fill {:d (str "M" (:r g) " " y0 " l-11 -6 v12 z")}]
     (for [[v e n] [[1 "🙂" "Happy"] [0 "😐" "Neutral"] [-1 "🙁" "Unhappy"]]]
       ^{:key v} [:text.face {:x (- (:l g) 30) :y (geo/y g v) :text-anchor "middle" :dominant-baseline "central" :role "img" :aria-label n} e])
     [:text.lab {:x (+ (:l g) 8) :y (+ y0 20)} (if (> (count label) 60) (str (subs label 0 59) "…") label)]
     [:text.lab {:x (- (:r g) 12) :y (+ y0 20) :text-anchor "end"} (or end-label "Now")]]))

(defn- curve-line
  "The curve. Draws itself in when `draw-key` changes, or after `intro-delay` ms."
  [{:keys [d color draw-key intro-delay]}]
  (let [ref (react/useRef nil)
        last-key (react/useRef draw-key)]
    (react/useEffect
     (fn []
       (let [^js el (.-current ref)
             replay (or (some? intro-delay) (and (some? draw-key) (not= draw-key (.-current last-key))))]
         (set! (.-current last-key) draw-key)
         (if (and el replay (not (.-matches (js/matchMedia "(prefers-reduced-motion: reduce)"))))
           (let [L (.getTotalLength el)
                 _ (set! (.. el -style -strokeDasharray) (str L))
                 a (.animate el #js [#js {:strokeDashoffset L} #js {:strokeDashoffset 0}]
                             #js {:duration 1000 :delay (or intro-delay 0) :easing "ease-out" :fill "backwards"})]
             (set! (.-onfinish a) #(set! (.. el -style -strokeDasharray) ""))
             #(.cancel a))
           js/undefined)))
     #js [draw-key intro-delay])
    [:<>
     [:path.curve-halo {:d d}]
     [:path.curve {:ref ref :d d :style {:stroke color}}]]))

(defn- note
  [{:keys [s scale selected shown edit style picked on-pick]}]
  (let [r (geo/box-rect s)
        text-ref (react/useRef nil)
        [over set-over] (react/useState false)
        {:keys [id text]} s]
    (react/useLayoutEffect
     (fn [] (when (and (.-current text-ref) shown) (set-over (fit-font! (.-current text-ref)))) js/undefined)
     #js [text (:w r) (:h r) scale selected shown])
    (react/useEffect
     (fn []
       (when-let [^js ta (and selected (.-current text-ref))]
         (.focus ta #js {:preventScroll true})
         (when (.-setSelectionRange ta) (.setSelectionRange ta (count (.-value ta)) (count (.-value ta)))))
       js/undefined)
     #js [selected])
    (let [pickable (and on-pick shown)
          pick! #(on-pick id)]
      [:div (merge {:data-sticky id
                    :class ["note" "intro-pop" (when selected "sel") (when picked "picked") (when on-pick "pickable")
                            (when-not shown "concealed") (when over "over")]
                    :style (merge {:left (* (:bx r) scale) :top (* (:by r) scale) :width (* (:w r) scale)
                                   :height (* (:h r) scale) :z-index (:z s)}
                                  style)}
                   (when pickable
                     {:role "button" :tab-index 0 :aria-pressed (boolean picked)
                      :aria-label (str "Sticky: " (if (blank? text) "(empty)" (str/trim text)))
                      :on-click pick!
                      :on-key-down (fn [^js e] (when (#{"Enter" " "} (.-key e)) (.preventDefault e) (pick!)))}))
       (when (and selected edit)
         [:<>
          [:div.grip {:data-role "box" :title "Drag to move the note"}]
          [:textarea.note-text {:ref text-ref :value text :max-length 4000 :placeholder "Type, or leave empty"
                                :aria-label "Sticky text"
                                :on-change #((:update edit) id {:text (.. % -target -value)})
                                :on-key-down #(when (= "Escape" (.-key %)) ((:select edit) nil))}]])
       (when-not selected
         [:div.note-text {:ref text-ref} text])
       (when edit [:div.resize {:data-role "resize" :aria-hidden "true"}])])))

(defn- note-tools
  "Hide and Delete for the open note, on the side of it away from its pin and above every
  pin, so a fingertip on a button never lands on the pin."
  [{:keys [s scale edit]}]
  (let [{:keys [py bx by w h]} (geo/box-rect s)
        room (/ 60 scale) ; a row of buttons, in chart units
        below (if (< py (+ by (/ h 2))) (<= (+ by h room) H) (< by room))
        {:keys [id text]} s]
    [:div.tools {:class (when below "below")
                 :style {:left (max (* (+ bx w) scale) 180) :top (* (if below (+ by h) by) scale)}
                 :role "toolbar" :aria-label "Sticky"}
     (when-not (blank? text) [:button {:type "button" :on-click #((:hide edit) id)} "Hide"])
     [:button {:type "button" :on-click #((:remove edit) id)} "Delete"]]))

(defn board
  "Props:
    :stickies :curve-on :pins-only :start-label  the Gram
    :end-label    the right edge's label (\"Now\" unless given)
    :months :today-u  a Retrogram's months, and where today is if it's this year
    :color        the curve and pin colour
    :edit         editing functions (Interviewee only), see emogram.client.gram.editor
    :draw-key     change to replay the curve-drawing animation
    :intro        example mode: notes appear one by one, then the curve draws itself
    :label        accessible name
    :to-chart-ref a React ref that gets (fn [client-x client-y]) -> {:u :v} or nil
    :note-colors  the Researcher's colour per Sticky
    :picked :on-pick  read-only picking (Researcher)"
  [{:keys [stickies curve-on pins-only start-label end-label months today-u color edit draw-key intro label to-chart-ref note-colors picked on-pick]
    :or {color "var(--ink)"}}]
  (let [wrap (react/useRef nil)
        drag (react/useRef nil)
        [scale set-scale] (react/useState 0)
        [dragging-pin set-dragging-pin] (react/useState nil)
        by-id (fn [id] (some #(when (= id (:id %)) %) stickies))
        to-units (fn [cx cy]
                   (let [rect (.getBoundingClientRect (.-current wrap))]
                     {:x (/ (- cx (.-left rect)) scale)
                      :y (/ (- cy (.-top rect)) scale)
                      :inside (and (>= cx (.-left rect)) (<= cx (.-right rect)) (>= cy (.-top rect)) (<= cy (.-bottom rect)))}))
        ;; A fingertip rarely lands on a 16px pin, so a press near one grabs it.
        near-pin (fn [cx cy radius]
                   (let [{:keys [x y]} (to-units cx cy)]
                     (->> stickies
                          (map (fn [s] [(:id s) (* scale (js/Math.hypot (- (geo/x g (:u s)) x) (- (geo/y g (:v s)) y)))]))
                          (filter #(<= (second %) radius))
                          (sort-by second)
                          ffirst)))]
    (react/useLayoutEffect
     (fn []
       (let [el (.-current wrap)
             measure #(set-scale (/ (.-clientWidth el) W))
             ro (js/ResizeObserver. measure)]
         (.observe ro el)
         (measure)
         #(.disconnect ro)))
     #js [])

    (when to-chart-ref
      (set! (.-current to-chart-ref)
            (fn [cx cy]
              (when (pos? scale)
                (let [{:keys [x y inside]} (to-units cx cy)]
                  (when inside {:u (clamp (geo/u-at g x) 0 1) :v (clamp (geo/v-at g y) -1 1)}))))))

    (let [on-pointer-down
          (fn [^js e]
            (let [^js t (.-target e)]
              (when (and edit (<= (.-button e) 0) (not (.closest t ".tools")))
                (let [touch (not= "mouse" (.-pointerType e))
                      ^js pin-el (.closest t "[data-pin]")
                      ;; Near a pin, the pin wins: anywhere on the chart within 32px by touch
                      ;; (14px by mouse), and on a note's edge within 20px by touch.
                      near (when-not pin-el
                             (near-pin (.-clientX e) (.-clientY e)
                                       (cond (not (.closest t "[data-sticky]")) (if touch 32 14) touch 20 :else 0)))
                      ^js box (when-not near (.closest t "[data-sticky]"))
                      pin (or pin-el near)
                      id (or (some-> box (.getAttribute "data-sticky")) near (some-> pin-el (.getAttribute "data-pin")))]
                  ;; typing, placing the caret, scrolling
                  (when-not (and box (= "TEXTAREA" (.-tagName t)))
                    (let [s (when id (by-id id))
                          role (cond (not s) :bg (= "resize" (.. t -dataset -role)) :resize pin :pin :else :box)]
                      (set! (.-current drag) {:role role :id (:id s) :x0 (.-clientX e) :y0 (.-clientY e) :moved false
                                              :s s :r (when s (geo/box-rect s))})
                      (.setPointerCapture (.-current wrap) (.-pointerId e))
                      (.preventDefault e)))))))

          on-pointer-move
          (fn [^js e]
            (when-let [{:keys [x0 y0 moved s r role]} (.-current drag)]
              (when (and edit (pos? scale))
                (let [dxp (- (.-clientX e) x0) dyp (- (.-clientY e) y0)]
                  (when (or moved (>= (js/Math.hypot dxp dyp) 6))
                    (when (and (not moved) (= role :pin)) (set-dragging-pin (:id s)))
                    (set! (.-current drag) (assoc (.-current drag) :moved true))
                    (let [dx (/ dxp scale) dy (/ dyp scale)]
                      (when (and s r)
                        (case role
                          ;; Move the moment; the note stays where it is.
                          :pin (let [u (clamp (+ (:u s) (/ dx (- (:r g) (:l g)))) 0 1)
                                     v (clamp (- (:v s) (/ (* 2 dy) (- (:b g) (:t g)))) -1 1)]
                                 ((:update edit) (:id s) {:u u :v v :ox (- (:bx r) (geo/x g u)) :oy (- (:by r) (geo/y g v))}))
                          ;; Move only the note.
                          :box (let [bx (clamp (+ (:bx r) dx) 2 (- W (:w r) 2))
                                     by (clamp (+ (:by r) dy) 2 (- H (:h r) 2))]
                                 ((:update edit) (:id s) {:ox (- bx (:px r)) :oy (- by (:py r))}))
                          :resize ((:update edit) (:id s) {:w (clamp (+ (:w r) dx) 48 (- W 4)) :h (clamp (+ (:h r) dy) 34 (- H 4))})
                          nil))))))))

          on-pointer-up
          (fn [^js e]
            (let [{:keys [role id moved s] :as d} (.-current drag)]
              (set! (.-current drag) nil)
              (set-dragging-pin nil)
              (when (and d edit (not moved))
                (cond
                  (= role :bg) (if (:selected-id edit)
                                 ((:select edit) nil) ; first click away closes the open note
                                 (let [{:keys [x y]} (to-units (.-clientX e) (.-clientY e))]
                                   ((:create edit) (clamp (geo/u-at g x) 0 1) (clamp (geo/v-at g y) -1 1))))
                  id (do (when (and (= role :pin) (:hidden s)) ((:update edit) id {:hidden false})) ; clicking a hidden note's pin brings it back
                         ((:select edit) id))))))

          curve (when curve-on (make-curve stickies))
          ordered (sort-by :z stickies)
          shown? (fn [s] (or (= (:selected-id edit) (:id s))
                             (and (not (blank? (:text s))) (not (:hidden s)) (not pins-only))))
          intro-order (into {} (map-indexed (fn [i s] [(:id s) i]) (sort-by :u stickies)))
          delay-style (fn [s] (when intro {:animation-delay (str (* (intro-order (:id s)) intro-step) "ms")}))]
      [:div {:ref wrap
             :class ["board" (when edit "editable") (when intro "intro")]
             :style (if (pos? scale) {:height (* H scale)} {:aspect-ratio (str W " / " H)})
             :on-pointer-down on-pointer-down
             :on-pointer-move on-pointer-move
             :on-pointer-up on-pointer-up
             :on-pointer-cancel (fn [] (set! (.-current drag) nil) (set-dragging-pin nil))
             :on-click (when (and on-pick (not edit))
                         (fn [^js e] (when-not (.closest (.-target e) "[data-sticky]") (on-pick nil))))
             :aria-label (or label "Gram")
             :role "group"}
       [:svg.board-svg {:view-box (str "0 0 " W " " H) :aria-hidden "true"}
        [axes {:start-label start-label :end-label end-label :months months :today-u today-u}]
        (when curve
          [curve-line {:d (curve-path curve g) :color color :draw-key draw-key
                       :intro-delay (when intro (+ (* (count stickies) intro-step) 200))}])
        (when (and curve-on (not curve) (< (count stickies) 2))
          [:text.msg {:x (/ (+ (:l g) (:r g)) 2) :y (+ (:t g) 24) :text-anchor "middle"} "Add at least two Stickies to draw a curve"])
        (when (and (empty? stickies) edit)
          [:text.msg {:x (/ (+ (:l g) (:r g)) 2) :y (- (geo/y g 0) 16) :text-anchor "middle"} "Click or tap anywhere to add your first Sticky"])
        (for [s ordered
              :when (shown? s)
              :let [r (geo/box-rect s) end (geo/connector-end r)]
              :when end]
          ^{:key (:id s)} [:line.connector.intro-fade {:style (delay-style s) :x1 (:px r) :y1 (:py r) :x2 (:x end) :y2 (:y end)}])]
       (when (pos? scale)
         (for [s ordered]
           ^{:key (:id s)}
           [note {:s s :scale scale :selected (= (:selected-id edit) (:id s)) :shown (shown? s) :edit edit
                  :style (merge (when note-colors (colors/css-vars (get note-colors (:id s)))) (delay-style s))
                  :picked (= picked (:id s))
                  :on-pick (when-not edit on-pick)}]))
       (when (pos? scale)
         (for [s stickies
               :let [shown (shown? s) has-text (not (blank? (:text s)))]]
           ^{:key (:id s)}
           [:div {:data-pin (:id s)
                  :class ["pin" "intro-fade" (when (and (not shown) has-text) "note-hidden") (when (= dragging-pin (:id s)) "dragging")]
                  :style (merge {:left (* (geo/x g (:u s)) scale) :top (* (geo/y g (:v s)) scale)}
                                (when (or shown (not has-text)) {:background color})
                                (delay-style s))
                  :title (when-not has-text "Empty Sticky")}]))
       (when-let [s (and edit (pos? scale) (by-id (:selected-id edit)))]
         [note-tools {:s s :scale scale :edit edit}])])))
