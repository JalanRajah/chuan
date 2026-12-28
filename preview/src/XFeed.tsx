import type { ReactNode } from 'react'
import earth from './media/iss040e090540.jpg'
import rise from './media/as08-14-2383.jpg'
import surface from './media/as11-40-5903.jpg'
import tokyo from './media/tokyo.webp'
import kyoto from './media/kyoto.webp'
import ocean from './media/ocean.png'
import sea from './media/sea.jpg'

const faces = {
  night: (
    <svg viewBox="0 0 40 40" width="40" aria-hidden="true">
      <circle cx="20" cy="20" r="10" fill="#4b97f6" />
      <path d="M10 20C-7 36 39 23 32 14M7 26l25-12" fill="none" stroke="#f6fbff" strokeWidth="1.5" />
      <circle cx="29" cy="7" r="1.5" fill="#ffdd90" />
      <circle cx="9" cy="10" r="1" fill="white" />
    </svg>
  ),
  day: (
    <svg viewBox="0 0 40 40" width="40" aria-hidden="true">
      <circle cx="20" cy="19" r="11" fill="#fa7447" />
      <path d="m0 35 11-17 3 5 5-9 10 11 4-4 9 9v10H0Z" fill="#3c5670" />
      <path d="m0 29 8-2 8 2 13-4 13 5v10H0Z" fill="#112d48" />
      <path d="m14 23 5-9 4 5-3-1-1 2-2-1Z" fill="white" />
    </svg>
  ),
  film: (
    <svg viewBox="0 0 40 40" width="40" aria-hidden="true">
      <rect x="6" y="11" width="28" height="19" rx="5" fill="#146f75" />
      <circle cx="20" cy="21" r="6" fill="#b9eae7" />
      <circle cx="20" cy="21" r="4" fill="#146f75" />
    </svg>
  ),
  walker: <img src={sea} alt="" />,
}
function Entry({
  face,
  by,
  tag,
  age,
  children,
}: {
  face: keyof typeof faces
  by: string
  tag: string
  age: string
  children: ReactNode
}) {
  return (
    <div className="entry">
      <div className={'portrait ' + face}>{faces[face]}</div>
      <div className="writing">
        <div className="attribution">
          <strong>{by}</strong>
          <span>
            @{tag} · {age}
          </span>
        </div>
        {children}
      </div>
    </div>
  )
}

// Illustrative content only. The first photo is part of a post, not a fixed background.
export function XFeed() {
  return (
    <section className="x-reading scroller" aria-label="X 图文示例">
      <article>
        <img
          className="earth"
          src={earth}
          width={1280}
          height={851}
          draggable="false"
          alt="从国际空间站俯瞰夜色里的地球，城市灯光连成海岸线"
        />
        <Entry face="night" by="在轨日记" tag="orbit_note" age="9 分钟">
          <p>从空间站回看地球，才发现城市的灯光把海岸线描得这么清楚。</p>
        </Entry>
      </article>
      <article>
        <Entry face="day" by="光影档案" tag="frame_log" age="27 分钟">
          <p>一张地球，一位宇航员。更喜欢哪张？</p>
          <p className="topic">#阿波罗计划</p>
          <div className="photo-pair">
            <img src={rise} alt="从月球看地出" draggable="false" />
            <img src={surface} alt="站在月面的宇航员" draggable="false" />
          </div>
        </Entry>
      </article>
      <article>
        <Entry face="film" by="散步相机" tag="slow_lens" age="1 小时">
          <p>
            新月前后，适合去远离城市的地方拍星空。
            <br />
            出发前，记得先看一眼云量预报。
          </p>
          <img
            className="evening"
            src={tokyo}
            width={1050}
            height={660}
            alt="夜晚的东京街头"
            draggable="false"
          />
        </Entry>
      </article>
      <article>
        <Entry face="walker" by="街角档案" tag="after_ten" age="2 小时">
          <p>京都，八坂塔。天还没黑，沿街的灯就亮了。</p>
          <img
            className="evening"
            src={kyoto}
            width={1050}
            height={710}
            alt="傍晚时分的小路与八坂塔"
            draggable="false"
          />
        </Entry>
      </article>
      <article>
        <Entry face="night" by="在轨日记" tag="orbit_note" age="4 小时">
          <p>远看像一条白线，放大才看见浪里的人。</p>
          <img className="evening" src={ocean} alt="海浪与冲浪者" draggable="false" />
        </Entry>
      </article>
    </section>
  )
}
