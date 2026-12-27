import { Sun, Footprints, Utensils, Moon, GlassWater, BookOpen, HandHeart, Heart } from 'lucide-vue-next'

const categories = [
  { name: '晨间照料', icon: Sun, color: '#976313', bg: '#fff4d9' },
  { name: '陪同散步', icon: Footprints, color: '#176c54', bg: '#e2f3ec' },
  { name: '协助用餐', icon: Utensils, color: '#a4531d', bg: '#fff1e3' },
  { name: '午休照护', icon: Moon, color: '#6959a7', bg: '#f1ebfe' },
  { name: '补充饮水', icon: GlassWater, color: '#296aa3', bg: '#e8f2ff' },
  { name: '休闲陪伴', icon: BookOpen, color: '#aa5267', bg: '#ffedf1' },
  { name: '生活协助', icon: HandHeart, color: '#176c54', bg: '#e2f3ec' },
  { name: '其他照护', icon: Heart, color: '#a4531d', bg: '#fff1e3' },
]
export function categoryOf(name: string) {
  return categories.find(item => item.name === name) ?? categories[categories.length - 1]
}
export default categories
