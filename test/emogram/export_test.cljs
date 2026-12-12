(ns emogram.export-test
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [emogram.export.svg :refer [build-export-pages build-export-svg export-file-name]]
            [emogram.export.text :refer [fit-text wrap]]))

;; Every character is 0.6 x the font size wide.
(defn- measure [t size & _] (* (count t) size 0.6))

(defn- sticky [& {:as over}]
  (merge {:id "s1" :u 0.3 :v 0.5 :text "Got the offer" :w 150 :h 88 :ox 12 :oy -100 :hidden false :z 1} over))

(defn- gram [& {:as over}]
  (merge {:kind :gram :title "My Gram" :subtitle "Project" :anon false :exported-on "28 Nov 2026"
          :primer "Think about it" :start-label "When I joined" :stickies [(sticky)]
          :curve-on false :pins-only false :color "#2346a8"}
         over))

(defn- count-of [re s] (count (re-seq re s)))

(deftest wrap-and-fit-test
  (testing "wraps words to the width and splits words that are too long"
    ;; At size 10 each character is 6px wide.
    (is (= ["aa bb" "cc"] (wrap "aa bb cc" 10 30 measure)))
    (is (= ["aa" "bb" "cc"] (wrap "aa bb cc" 10 24 measure)))
    (is (= ["abcde" "fghij"] (wrap "abcdefghij" 10 30 measure)))
    (is (= ["one" "two"] (wrap "one\ntwo" 10 300 measure))))

  (testing "shrinks the font until the text fits, then clips with an ellipsis"
    (is (= 22 (:size (fit-text "Hi" {:w 150 :h 88} measure))))
    (let [long-fit (fit-text (str/join (repeat 400 "word ")) {:w 150 :h 88} measure)]
      (is (= 10 (:size long-fit)))
      (is (:clipped long-fit))
      (is (str/ends-with? (peek (:lines long-fit)) "…")))))

(deftest build-export-svg-test
  (testing "draws each Sticky in the Researcher's colour for it, yellow otherwise"
    (let [two [(sticky) (sticky :id "s2" :u 0.7 :text "Reorg")]
          plain (build-export-svg (gram :stickies two) measure)
          coloured (build-export-svg (gram :stickies two :sticky-colors {"s2" "blue"}) measure)]
      (is (str/includes? plain "fill=\"#ffe98a\""))
      (is (not (str/includes? plain "fill=\"#c7e3ff\"")))
      (is (str/includes? coloured "fill=\"#ffe98a\""))
      (is (str/includes? coloured "fill=\"#c7e3ff\""))))

  (testing "escapes what people typed"
    (let [svg (build-export-svg (gram :stickies [(sticky :text "<script>alert(1)</script> & co")]) measure)]
      (is (not (str/includes? svg "<script>")))
      (is (str/includes? svg "&lt;script&gt;"))
      (is (str/includes? svg "&amp; co"))))

  (testing "leaves hidden notes and pins-only notes out, but keeps the pins"
    (let [hidden (build-export-svg (gram :stickies [(sticky :hidden true)]) measure)]
      (is (not (str/includes? hidden "Got the offer")))
      (is (str/includes? hidden "<circle")))
    (is (not (str/includes? (build-export-svg (gram :pins-only true) measure) "Got the offer"))))

  (testing "draws the curve only once it's been drawn"
    (let [two [(sticky) (sticky :id "s2" :u 0.7 :v -0.4)]
          off (build-export-svg (gram :stickies two) measure)
          on (build-export-svg (gram :stickies two :curve-on true) measure)]
      (is (= (inc (count-of #"<path" off)) (count-of #"<path" on)))))

  (testing "marks the name-free version"
    (is (str/includes? (build-export-svg (gram :anon true) measure) "Names removed"))
    (is (not (str/includes? (build-export-svg (gram) measure) "Names removed"))))

  (testing "draws the Overlay legend, curves and highlights"
    (let [svg (build-export-svg {:kind :overlay :title "Overlay" :subtitle "x" :anon true :exported-on "today"
                                 :legend [{:label "Interviewee 1" :color "#111111" :start "Jan"}]
                                 :curves [{:color "#111111" :pins [{:u 0 :v 0} {:u 1 :v 1}]}]
                                 :regions [{:cells [[1 2]] :ids #{"a"} :band 0 :u0 0 :u1 0.1 :v-lo 0 :v-hi 0.1}]
                                 :grid {:cols 48 :rows 24}}
                                measure)]
      (is (str/includes? svg "Interviewee 1"))
      (is (str/includes? svg "fill-opacity=\"0.38\"")))))

(defn- overlay-input [& {:as over}]
  (merge {:kind :overlay :title "Overlay" :subtitle "x" :anon false :exported-on "today"
          :legend [{:label "Aisha" :color "#111111" :start "Jan"}]
          :curves [{:color "#111111" :pins [{:u 0 :v 0} {:u 1 :v 1}]}]
          :regions [{:cells [[1 2] [2 2]] :ids #{"a" "b"} :band 1 :u0 0 :u1 0.1 :v-lo 0.5 :v-hi 0.7}
                    {:cells [[30 20]] :ids #{"a" "b"} :band -1 :u0 0.6 :u1 0.7 :v-lo -0.8 :v-hi -0.6}]
          :grid {:cols 48 :rows 24}
          :with-notes true
          :highlights [{:n 1 :title "A high point: 2 of 2 people" :detail "About 0–10%"
                        :people [{:label "Aisha" :color "#111111" :notes [{:text "Accepted the offer"}]}
                                 {:label "Ben" :color "#222222" :notes []}]}
                       {:n 2 :title "A low point: 2 of 2 people" :detail "About 60–70%"
                        :people [{:label "Aisha" :color "#111111" :notes [{:text "No laptop for a week" :color "blue"}]}
                                 {:label "Ben" :color "#222222" :notes [{:text "Waiting for access"}]}]}]}
         over))

(defn- height [svg] (parse-long (second (re-find #"height=\"(\d+)\"" svg))))

(deftest highlight-notes-test
  (testing "numbers each highlighted area and lists its Stickies below the chart"
    (let [svg (build-export-svg (overlay-input) measure)]
      (is (> (height svg) 900) "taller than the chart alone")
      (is (str/includes? svg "Stickies in each highlight"))
      (is (= 2 (count-of #"stroke-width=\"1.6\"" svg)) "an outline per area")
      (is (= 4 (count-of #"font-weight=\"700\" fill=\"#ffffff\" text-anchor=\"middle\">[12]<" svg))
          "each number on the chart and again in the list")
      (doseq [text ["Accepted the offer" "No laptop for a week" "Waiting for access" "A low point: 2 of 2 people"]]
        (is (str/includes? svg text)))
      (is (str/includes? svg "Curve only, no Sticky here:") "Ben has no Sticky near area 1")
      (is (str/includes? svg "fill=\"#c7e3ff\"") "Sticky colours carry over")))

  (testing "stripes a far-apart place in purple, numbered in purple too"
    (let [apart {:kind :apart :cells [[10 3] [10 4] [10 5]] :ids #{"a" "b"} :levels {"a" 0.8 "b" -0.7}
                 :gap 1.5 :u0 0.2 :u1 0.25 :v-lo -0.7 :v-hi 0.8}
          svg (build-export-svg (overlay-input :regions [apart]
                                               :highlights [{:n 1 :kind :apart :title "Furthest apart: 2 of 2 people" :detail "About 20–25%"
                                                             :people [{:label "Aisha +0.80" :color "#111111" :notes [{:text "Loved it"}]}
                                                                      {:label "Ben -0.70" :color "#222222" :notes [{:text "Hated it"}]}]}])
                                measure)]
      (is (str/includes? svg "<pattern id=\"apart-hatch\""))
      (is (= 3 (count-of #"fill=\"url\(#apart-hatch\)\"" svg)))
      (is (not (str/includes? svg "fill-opacity=\"0.38\"")) "no yellow")
      (is (= 2 (count-of #"r=\"13\" fill=\"#7c3aed\"" svg)) "purple number on the chart and in the list")
      (doseq [text ["Furthest apart: 2 of 2 people" "Aisha +0.80" "Hated it"]]
        (is (str/includes? svg text)))))

  (testing "without the option, the Overlay export is the chart alone"
    (let [svg (build-export-svg (overlay-input :with-notes false) measure)]
      (is (= 900 (height svg)))
      (is (not (str/includes? svg "Accepted the offer")))
      (is (zero? (count-of #"stroke-width=\"1.6\"" svg)))))

  (testing "a PDF puts the chart on the first page and the list on the pages after"
    (let [[chart & notes] (build-export-pages (overlay-input) measure)]
      (is (= 900 (height chart)))
      (is (str/includes? chart "stroke-width=\"1.6\"") "the chart keeps its numbered outlines")
      (is (not (str/includes? chart "Accepted the offer")))
      (is (= 1 (count notes)))
      (is (str/includes? (first notes) "page 2 of 2"))))

  (testing "a long list runs over several pages, repeating a split highlight's header"
    (let [many (vec (for [i (range 30)] {:label (str "Person " i) :color "#111111" :notes [{:text (str "Note " i)}]}))
          pages (build-export-pages (overlay-input :highlights [{:n 1 :title "A high point" :detail "x" :people many}]) measure)
          all (str/join pages)]
      (is (> (count pages) 2))
      (is (str/includes? all "A high point (continued)"))
      (doseq [i (range 30)] (is (str/includes? all (str "Note " i)) "nothing is lost between pages"))))

  (testing "a Gram export is unchanged by the option"
    (is (= (build-export-svg (gram) measure) (build-export-svg (assoc (gram) :with-notes true) measure)))
    (is (= 1 (count (build-export-pages (gram) measure))))))

(deftest export-file-name-test
  (testing "names the file after what was exported"
    (let [d (js/Date. 2026 10 28)]
      (is (= "emogram-overlay-names-removed-2026-11-28.png" (export-file-name "Overlay" true "png" d)))
      (is (= "emogram-chen-wei-s-gram-2026-11-28.pdf" (export-file-name "Chen Wei's Gram" false "pdf" d))))))

(deftest bands-test
  (testing "stripes the highest and lowest bands green and red, under the other areas, numbered in their colours"
    (let [band (fn [kind r] {:kind kind :cells (vec (for [j (range 48)] [j r])) :ids #{"a"} :levels {"a" 0.9}
                             :pins {"a" "s1"} :u0 0 :u1 1 :v-lo 0.8 :v-hi 0.95})
          svg (build-export-svg (overlay-input :regions [{:cells [[1 2]] :ids #{"a"} :band 1 :u0 0 :u1 0.1 :v-lo 0.5 :v-hi 0.7}
                                                         (band :peaks 1) (band :troughs 22)]
                                               :highlights [{:n 1 :title "A high point: 1 of 1 people" :detail "x" :people []}
                                                            {:n 2 :kind :peaks :title "Highest points: 1 of 1 people"
                                                             :detail "Each person's highest moment, highest first"
                                                             :people [{:label "Aisha +0.90" :color "#111111" :notes [{:text "Best day"}]}]}
                                                            {:n 3 :kind :troughs :title "Lowest points: 1 of 1 people" :detail "y" :people []}])
                                measure)
          first-band (str/index-of svg "url(#peaks-hatch)\"/>")
          first-yellow (str/index-of svg "fill-opacity=\"0.38\"")]
      (is (str/includes? svg "<pattern id=\"peaks-hatch\""))
      (is (str/includes? svg "<pattern id=\"troughs-hatch\""))
      (is (= 48 (count-of #"fill=\"url\(#peaks-hatch\)\"" svg)))
      (is (= 48 (count-of #"fill=\"url\(#troughs-hatch\)\"" svg)))
      (is (< first-band first-yellow) "drawn under the yellow area")
      (is (= 2 (count-of #"r=\"13\" fill=\"#16a34a\"" svg)) "green number on the chart and in the list")
      (is (= 2 (count-of #"r=\"13\" fill=\"#dc2626\"" svg)))
      (doseq [text ["Highest points: 1 of 1 people" "Aisha +0.90" "Best day"]]
        (is (str/includes? svg text)))))
  (testing "no band patterns without bands"
    (is (not (str/includes? (build-export-svg (overlay-input :with-notes false) measure) "peaks-hatch")))))

(defn- journeys-input [& {:as over}]
  (merge {:kind :journeys :title "Journeys: 3 people" :subtitle "Project · Best fit: 1 group" :anon false
          :exported-on "12 Dec 2026"
          :groups [{:title "Group 1: Dipped early, then recovered"
                    :curves [{:color "#111111" :pins [{:u 0 :v 0.3} {:u 0.3 :v -0.6} {:u 1 :v 0.6}]}]
                    :mean (vec (repeat 24 0.1)) :members "3 people: Aisha, Ben, Chen"
                    :average "On average: lowest -0.60, early (30%); ends +0.60, 1.20 above that lowest point."}]
          :note "With fewer than about 8 people, groups say little: read them as a starting point."
          :headings ["Name" "Lowest point" "Highest point" "Start → end" "Recovered" "Dips" "Shape"]
          :rows (for [n ["Aisha" "Ben" "Chen"]]
                  {:label n :color "#111111" :cells ["-0.60, early (30%)" "+0.60, late (100%)" "+0.30 → +0.60" "1.20" "1" "Dipped early, then recovered"]})}
         over))

(deftest journeys-test
  (testing "draws each group with its curves and average, then a row per person"
    (let [svg (build-export-svg (journeys-input) measure)]
      (doseq [text ["Journeys: 3 people" "Group 1: Dipped early, then recovered" "3 people: Aisha, Ben, Chen"
                    "On average: lowest -0.60" "Each person&#39;s shape" "Lowest point" "Start → end" "Chen"]]
        (is (str/includes? svg text) text))
      (is (= 2 (count-of #"<path d=" svg)) "one member curve and the average")
      (is (= 3 (count-of #">Dipped early, then" svg)) "the Shape cell of each row")))
  (testing "without groups, says why instead"
    (let [svg (build-export-svg (journeys-input :groups [] :note "Grouping needs at least 3 people with a curve switched on.") measure)]
      (is (str/includes? svg "Grouping needs at least 3 people"))
      (is (not (str/includes? svg "Group 1")))))
  (testing "the image grows with the table; a PDF carries the rest onto pages that repeat the header"
    (let [many (journeys-input :rows (for [i (range 40)] {:label (str "Person " i) :color "#111111" :cells ["a" "b" "c" "d" "e" "f"]}))
          height #(js/parseFloat (second (re-find #"height=\"([\d.]+)\"" %)))
          [first-page & later :as pages] (build-export-pages many measure)]
      (is (> (height (build-export-svg many measure)) 900))
      (is (= 900 (height first-page)))
      (is (seq later))
      (is (= 40 (reduce + (map #(count-of #"Person \d+" %) pages))) "every person once")
      (is (every? #(str/includes? % "Lowest point") pages))
      (is (str/includes? (last pages) (str "page " (count pages) " of " (count pages)))))))
