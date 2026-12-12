(ns emogram.client.journeys
  "Under the Overlay: groups of people whose journeys look alike, and a table of each person's
  shape measures. Both use the people switched on in the Overlay, and its Hide names."
  (:require ["react" :as react]
            [emogram.gram.curve :refer [curve-path]]
            [emogram.gram.geometry :as geo]
            [emogram.gram.journeys :as j]))

(def ^:private mini (geo/make-geom 320 150 {:l 6 :r 6 :t 8 :b 8}))

(defn- level [v] (str (if (>= v 0) "+" "") (.toFixed v 2)))
(defn- pct [u] (str (js/Math.round (* 100 u)) "%"))

(defn- moment
  "Like \"-0.70, early (30%)\"."
  [{:keys [u v]}]
  (str (level v) ", " (j/timing u) " (" (pct u) ")"))

(defn- mean-path [mean]
  (apply str (map-indexed (fn [i v] (str (if (zero? i) "M" "L")
                                         (.toFixed (geo/x mini (/ (+ i 0.5) j/samples)) 1) " "
                                         (.toFixed (geo/y mini v) 1)))
                          mean)))

(defn- group-card [{:keys [n group by-id name]}]
  (let [{:keys [ids mean shape]} group
        members (map by-id ids)
        title (str "Group " n ": " (j/label shape))]
    [:div.card.journey-group {:role "group" :aria-label title}
     [:h3 title]
     [:svg.journey-mini {:view-box "0 0 320 150" :role "img"
                         :aria-label (str "The curves of " (count ids) " people, with their average as a thick line")}
      [:line.journey-zero {:x1 (:l mini) :x2 (:r mini) :y1 (geo/y mini 0) :y2 (geo/y mini 0)}]
      (for [p members]
        ^{:key (:user-id p)}
        [:path {:d (curve-path (:curve p) mini 60) :fill "none" :stroke (:color p) :stroke-width 2 :opacity 0.55}])
      [:path.journey-mean {:d (mean-path mean)}]]
     [:p.small (str (count ids) (if (= 1 (count ids)) " person: " " people: "))
      (interpose ", " (for [p members] ^{:key (:user-id p)} [:strong (name p)]))]
     [:p.small.muted (str "On average: lowest " (moment (:low shape)) "; ends " (level (:end shape))
                          ", " (.toFixed (:recovery shape) 2) " above that lowest point.")]]))

(def ^:private columns
  "The shape table's columns: heading, how to sort, and what to show."
  [["Name" nil nil]
   ["Lowest point" (comp :v :low) #(moment (:low %))]
   ["Highest point" (comp :v :high) #(moment (:high %))]
   ["Start → end" :trend #(str (level (:start %)) " → " (level (:end %)))]
   ["Recovered" :recovery #(.toFixed (:recovery %) 2)]
   ["Dips" :dips :dips]
   ["Shape" nil #(j/label %)]])

(defn- shape-table [{:keys [people name]}]
  (let [[sort-col set-sort-col] (react/useState nil)
        rows (cond->> (for [p people :let [s (j/shape (:stickies p))] :when s] [p s])
               sort-col (sort-by (comp (second (columns sort-col)) second)))]
    [:div.tablewrap
     [:table.journey-table
      [:thead
       (into [:tr]
             (for [[i [heading key-fn]] (map-indexed vector columns)]
               ^{:key heading}
               [:th {:aria-sort (if (= i sort-col) "ascending" "none")}
                (if key-fn
                  [:button.th-sort {:type "button" :on-click #(set-sort-col (when (not= i sort-col) i))}
                   heading (when (= i sort-col) " ↑")]
                  heading)]))]
      (into [:tbody]
            (for [[p s] rows]
              ^{:key (:user-id p)}
              (into [:tr [:td [:span.swatch {:style {"--c" (:color p)}}] (name p)]]
                    (for [[heading _ show] (rest columns)] ^{:key heading} [:td.small (show s)]))))]]))

(defn journeys
  "The Journeys section. `people` are those switched on in the Overlay, each with :user-id
  :color :curve :stickies; `name` gives the name to show."
  [{:keys [people name]}]
  (let [[k set-k] (react/useState nil)
        with-curves (filterv :curve people)
        groups (react/useMemo #(j/group (for [p with-curves] {:id (:user-id p) :curve (:curve p)}) k)
                              #js [people k])
        by-id (into {} (map (juxt :user-id identity)) with-curves)]
    [:section.stack {:aria-labelledby "journeys-title"}
     [:div.row
      [:h2 {:id "journeys-title"} "Journeys"]
      [:span.spacer]
      (when (>= (count with-curves) 3)
        [:label.row.small {:style {:gap 6}} "Groups"
         (into [:select.input {:style {:width "auto"} :value (or k "auto")
                               :on-change #(let [v (.. % -target -value)] (set-k (when (not= v "auto") (js/parseInt v 10))))}
                [:option {:value "auto"} "Best fit"]]
               (for [n (range 1 (min (inc j/max-groups) (count with-curves)))] ^{:key n} [:option {:value n} n]))])]
     [:p.small.muted "Worked out from the shape of each curve, not from what the Stickies say. Curves count as alike when they rise and fall the same way, even if a little earlier or later. Each person's curve runs from their own start to now, so shapes compare even when people mean different periods. It uses the people switched on above."]
     (if groups
       [:div.journey-groups
        (for [[i gr] (map-indexed vector groups)]
          ^{:key (first (:ids gr))} [group-card {:n (inc i) :group gr :by-id by-id :name name}])]
       [:p.muted "Grouping needs at least 3 people with a curve switched on."])
     (when (and groups (< (count with-curves) 8))
       [:p.small.muted "With fewer than about 8 people, groups say little: read them as a starting point."])
     [:h3 "Each person's shape"]
     [:p.small.muted "Click a heading to sort. A dip is a fall of at least 0.25 followed by a rise of at least 0.25. Recovered is how far their feeling at the end is above their lowest point."]
     [shape-table {:people people :name name}]]))
